package dev.zen.app.ui.settings

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.zen.core.common.ZenCapsule
import dev.zen.core.database.CapsuleRestoreJournal
import dev.zen.core.database.ZenDatabase
import dev.zen.core.database.ZenMigrations
import dev.zen.feature.liminal.data.MicrophoneLease
import dev.zen.feature.liminal.data.VoiceMemoStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

internal fun archiveSchema(manifest: String): Int? = Regex(""""schema"\s*:\s*(\d+)""").find(manifest)?.groupValues?.get(1)?.toIntOrNull()

internal fun archiveFileName(raw: String): String? {
    val name = raw.substringAfterLast('/')
    return name.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,80}")) }
}

/** Points where a test can interrupt a restore after the live copy exists. */
class ArchiveFaults(
    var beforeDatabaseReplace: () -> Unit = {},
    var beforeLiveBytes: () -> Unit = {},
    var beforeMemoReplace: () -> Unit = {},
    var beforeCommit: () -> Unit = {},
)

/**
 * Seals a checkpointed database and its voice memos. Restore validates the whole set in cache,
 * then replaces the database and memos together. Any failure, including a crash after the backup
 * journal is written, puts the previous files back.
 */
class CapsuleArchive(
    private val context: Context,
    private val database: ZenDatabase,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val faults: ArchiveFaults = ArchiveFaults(),
) {
    var requiresRelaunch: Boolean = false
        private set

    suspend fun export(passphrase: CharArray, destination: Uri) = withContext(io) {
        exclusive {
            try {
                val current = consistentVersion()
                val stage = File(context.cacheDir, "capsule-seal-" + System.nanoTime()).apply { mkdirs() }
                try {
                    val db = File(stage, "zen.db")
                    copyFile(context.getDatabasePath("zen.db"), db)
                    val files = mutableListOf("zen.db" to db)
                    File(context.filesDir, "liminal_memos").listFiles().orEmpty().filter { it.isFile }.forEach { memo ->
                        archiveFileName(memo.name)?.let { name ->
                            val copy = File(stage, name)
                            copyFile(memo, copy)
                            files += "memos/$name" to copy
                        }
                    }
                    val manifest = File(stage, "manifest.json")
                    manifest.writeText("""{"schema":$current}""")
                    files += "manifest.json" to manifest
                    val out = context.contentResolver.openOutputStream(destination) ?: error("Could not write the archive")
                    out.use { ZenCapsule.sealFiles(passphrase, files, it) }
                } finally {
                    stage.deleteRecursively()
                }
            } finally {
                passphrase.fill('\u0000')
            }
        }
    }

    suspend fun restore(passphrase: CharArray, source: Uri) = withContext(io) {
        exclusive {
            if (CapsuleRestoreJournal.journal(context).exists()) {
                passphrase.fill('\u0000')
                error("Restore recovery pending")
            }
            var ownsFiles = false
            var ownsMic = false
            val stage = File(context.cacheDir, "capsule-" + System.nanoTime()).apply { mkdirs() }
            try {
                coroutineContext.ensureActive()
                val input = context.contentResolver.openInputStream(source) ?: error("Could not read the archive")
                val plain = File(stage, "plain.bin")
                input.use { stream ->
                    plain.outputStream().use { ZenCapsule.decryptTo(passphrase, stream, it) }
                }
                val unpacked = File(stage, "unpacked").apply { mkdirs() }
                ZenCapsule.unpackTo(plain) { name ->
                    val dest = when {
                        name == "zen.db" || name == "manifest.json" -> File(unpacked, name)

                        name.startsWith("memos/") -> {
                            val safe = archiveFileName(name) ?: error("Unsafe recording name")
                            File(unpacked, "memos").apply { mkdirs() }
                            File(File(unpacked, "memos"), safe)
                        }

                        else -> error("Unexpected archive entry")
                    }
                    dest.parentFile?.mkdirs()
                    dest.outputStream()
                }
                plain.delete()
                val manifest = File(unpacked, "manifest.json").takeIf { it.isFile }?.readText() ?: error("Missing manifest")
                val schema = archiveSchema(manifest) ?: error("Missing manifest")
                val current = database.openHelper.readableDatabase.version
                require(schema in 1..current) { "Unsupported archive" }
                val stagedDb = File(unpacked, "zen.db").takeIf { it.isFile } ?: error("Missing database")
                val stagedMemos = File(unpacked, "memos")
                val migrated = migrateAndVerify(stagedDb, stagedMemos, current)
                requireSpace(migrated, stagedMemos)
                faults.beforeDatabaseReplace()
                coroutineContext.ensureActive()
                ownsFiles = VoiceMemoStore.mutations.tryLock()
                check(ownsFiles) { "Recording files are busy" }
                ownsMic = MicrophoneLease.tryAcquire()
                check(ownsMic) { "Microphone in use" }
                consistentVersion()
                // Drain Room writers before copying any bytes. A final commit can still
                // land in the WAL between checkpoint and close, so keep sidecars too.
                database.close()
                requiresRelaunch = true
                backupLive()
                CapsuleRestoreJournal.mark(context, CapsuleRestoreJournal.BACKED_UP)
                coroutineContext.ensureActive()
                replaceDatabase(migrated)
                CapsuleRestoreJournal.mark(context, CapsuleRestoreJournal.DATABASE_REPLACED)
                faults.beforeMemoReplace()
                coroutineContext.ensureActive()
                replaceMemos(stagedMemos)
                CapsuleRestoreJournal.mark(context, CapsuleRestoreJournal.MEMOS_REPLACED)
                faults.beforeCommit()
                verifyLive()
                CapsuleRestoreJournal.clear(context)
            } catch (thrown: Throwable) {
                CapsuleRestoreJournal.rollbackIfNeeded(context)
                throw thrown
            } finally {
                if (ownsMic) MicrophoneLease.release()
                if (ownsFiles) VoiceMemoStore.mutations.unlock()
                stage.deleteRecursively()
                passphrase.fill('\u0000')
                context.getDatabasePath("zen-restore-probe.db").delete()
                File(context.getDatabasePath("zen-restore-probe.db").path + "-wal").delete()
                File(context.getDatabasePath("zen-restore-probe.db").path + "-shm").delete()
            }
        }
    }

    fun reopen() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        kotlin.system.exitProcess(0)
    }

    private fun consistentVersion(): Int {
        val sql = database.openHelper.writableDatabase
        val cursor = sql.query("PRAGMA wal_checkpoint(FULL)")
        cursor.use {
            require(it.moveToFirst()) { "Could not checkpoint the database" }
            val busy = it.getInt(0)
            val log = it.getInt(1)
            val checkpointed = it.getInt(2)
            require(busy == 0 && log == checkpointed) { "Could not checkpoint the database" }
        }
        return sql.version
    }

    private fun migrateAndVerify(staged: File, memos: File, current: Int): File {
        val probeName = "zen-restore-probe.db"
        val probePath = context.getDatabasePath(probeName)
        probePath.parentFile?.mkdirs()
        copyFile(staged, probePath)
        File(probePath.path + "-wal").delete()
        File(probePath.path + "-shm").delete()
        val probe = Room.databaseBuilder(context, ZenDatabase::class.java, probeName)
            .addMigrations(*ZenMigrations.ALL)
            .build()
        try {
            val sql = probe.openHelper.writableDatabase
            require(sql.version == current) { "Unsupported database" }
            integrity(sql)
            val tables = mutableSetOf<String>()
            sql.query("SELECT name FROM sqlite_master WHERE type='table'").use { cursor ->
                while (cursor.moveToNext()) tables += cursor.getString(0)
            }
            require("liminal_events" in tables && "liminal_sessions" in tables && "session_log" in tables) {
                "Archive schema does not match Zen"
            }
            sql.query("SELECT audio_memo_path FROM liminal_events WHERE audio_memo_path IS NOT NULL").use { cursor ->
                while (cursor.moveToNext()) {
                    val name = archiveFileName(cursor.getString(0) ?: continue) ?: error("A recording name is unsafe")
                    require(File(memos, name).isFile) { "A recording is missing from the archive" }
                }
            }
        } finally {
            probe.close()
        }
        return probePath
    }

    private fun integrity(sql: SupportSQLiteDatabase) {
        sql.query("PRAGMA integrity_check").use { cursor ->
            require(cursor.moveToFirst() && cursor.getString(0) == "ok") { "Database failed integrity check" }
        }
    }

    private fun verifyLive() {
        val path = context.getDatabasePath("zen.db")
        val sql = SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val cursor = sql.rawQuery("PRAGMA integrity_check", null)
            cursor.use {
                require(it.moveToFirst() && it.getString(0) == "ok") { "Restored database failed integrity check" }
            }
        } finally {
            sql.close()
        }
    }

    private fun requireSpace(db: File, memos: File) {
        val memoBytes = memos.listFiles().orEmpty().sumOf { if (it.isFile) it.length() else 0L }
        val need = (db.length() + memoBytes) * 3
        val free = context.filesDir.usableSpace
        require(free > need) { "Not enough space" }
    }

    private fun backupLive() {
        CapsuleRestoreJournal.clear(context)
        check(!CapsuleRestoreJournal.root(context).exists()) { "Could not remove the previous backup" }
        val live = context.getDatabasePath("zen.db")
        copyFile(live, CapsuleRestoreJournal.backupDatabase(context))
        val wal = File(live.path + "-wal")
        val shm = File(live.path + "-shm")
        if (wal.exists()) copyFile(wal, CapsuleRestoreJournal.backupWal(context))
        if (shm.exists()) copyFile(shm, CapsuleRestoreJournal.backupShm(context))
        val memos = File(context.filesDir, "liminal_memos")
        if (memos.exists()) {
            CapsuleRestoreJournal.noteMemosAbsent(context, false)
            memos.copyRecursively(CapsuleRestoreJournal.backupMemos(context), overwrite = true)
        } else {
            CapsuleRestoreJournal.backupMemos(context).deleteRecursively()
            CapsuleRestoreJournal.noteMemosAbsent(context, true)
        }
    }

    private fun replaceDatabase(migrated: File) {
        CapsuleRestoreJournal.mark(context, CapsuleRestoreJournal.REPLACING_DATABASE)
        faults.beforeLiveBytes()
        val live = context.getDatabasePath("zen.db")
        File(live.path + "-wal").delete()
        File(live.path + "-shm").delete()
        val incoming = File(live.parentFile, "zen.db.incoming")
        copyFile(migrated, incoming)
        require(incoming.renameTo(live) || incoming.copyTo(live, overwrite = true).exists()) { "Could not replace the database" }
        incoming.delete()
    }

    private fun replaceMemos(staged: File) {
        CapsuleRestoreJournal.mark(context, CapsuleRestoreJournal.REPLACING_MEMOS)
        val live = File(context.filesDir, "liminal_memos")
        val holding = File(context.filesDir, "liminal_memos.replacing")
        if (live.exists()) {
            holding.deleteRecursively()
            require(
                live.renameTo(holding) || live.copyRecursively(holding, overwrite = true).let {
                    live.deleteRecursively()
                    true
                },
            ) {
                "Could not move recordings aside"
            }
        }
        try {
            live.mkdirs()
            staged.listFiles().orEmpty().filter { it.isFile }.forEach { file ->
                val name = archiveFileName(file.name) ?: return@forEach
                copyFile(file, File(live, name))
            }
            holding.deleteRecursively()
        } catch (thrown: Throwable) {
            live.deleteRecursively()
            if (holding.exists()) holding.renameTo(live)
            throw thrown
        }
    }

    private fun copyFile(from: File, to: File) {
        to.parentFile?.mkdirs()
        from.inputStream().use { input ->
            to.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
                output.fd.sync()
            }
        }
    }

    private inline fun <T> exclusive(block: () -> T): T {
        check(busy.compareAndSet(false, true)) { "An archive is already running" }
        try {
            return block()
        } finally {
            busy.set(false)
        }
    }

    private companion object {
        val busy = AtomicBoolean(false)
    }
}
