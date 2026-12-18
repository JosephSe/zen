package dev.zen.app.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.zen.core.common.ZenCapsule
import dev.zen.core.database.ZenDatabase
import java.io.File

internal fun archiveSchema(manifest: String): Int? = Regex(""""schema"\s*:\s*(\d+)""").find(manifest)?.groupValues?.get(1)?.toIntOrNull()

internal fun archiveFileName(raw: String): String? {
    val name = raw.substringAfterLast('/')
    return name.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,80}")) }
}

/**
 * Seals the live database and voice memos. Restore verifies the capsule in cache and only then
 * replaces the database file. A failed passphrase or a bad manifest leaves the live files alone.
 */
class CapsuleArchive(
    private val context: Context,
    private val database: ZenDatabase,
) {
    fun export(passphrase: CharArray, destination: Uri) {
        val current = database.openHelper.readableDatabase.version
        database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").close()
        val entries = linkedMapOf<String, ByteArray>()
        entries["zen.db"] = context.getDatabasePath("zen.db").readBytes()
        File(context.filesDir, "liminal_memos").listFiles().orEmpty().filter { it.isFile }.forEach { file ->
            archiveFileName(file.name)?.let { entries["memos/$it"] = file.readBytes() }
        }
        entries["manifest.json"] = """{"schema":$current}""".toByteArray()
        context.contentResolver.openOutputStream(destination)?.use { out ->
            ZenCapsule.sealTo(passphrase, entries, out)
        } ?: error("Could not write the archive")
    }

    fun restore(passphrase: CharArray, source: Uri) {
        val stage = File(context.cacheDir, "capsule-" + System.nanoTime()).apply { mkdirs() }
        var swapped = false
        val live = context.getDatabasePath("zen.db")
        val backup = File(live.parentFile, "zen.db.pre-restore")
        try {
            val sealed = context.contentResolver.openInputStream(source)?.use { it.readBytes() } ?: error("Could not read the archive")
            val opened = ZenCapsule.open(passphrase, sealed)
            val schema = opened["manifest.json"]?.let { archiveSchema(it.decodeToString()) } ?: error("Missing manifest")
            val current = database.openHelper.readableDatabase.version
            require(schema in 1..current) { "Unsupported archive" }
            val dbBytes = opened["zen.db"] ?: error("Missing database")
            val staged = File(stage, "zen.db").apply { writeBytes(dbBytes) }
            val sql = android.database.sqlite.SQLiteDatabase.openDatabase(staged.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY)
            val version = sql.version
            sql.close()
            require(version in 1..current) { "Unsupported database" }
            val incoming = opened.filterKeys { it.startsWith("memos/") }
            database.close()
            swapped = true
            if (live.exists()) live.copyTo(backup, overwrite = true)
            File(live.path + "-wal").delete()
            File(live.path + "-shm").delete()
            staged.copyTo(live, overwrite = true)
            val memos = File(context.filesDir, "liminal_memos").apply { mkdirs() }
            incoming.forEach { (path, body) ->
                val name = archiveFileName(path) ?: return@forEach
                File(memos, name).writeBytes(body)
            }
            backup.delete()
        } catch (thrown: Throwable) {
            if (swapped && backup.exists()) {
                backup.copyTo(live, overwrite = true)
            }
            throw thrown
        } finally {
            stage.deleteRecursively()
            passphrase.fill('\u0000')
        }
    }

    fun reopen() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        kotlin.system.exitProcess(0)
    }
}
