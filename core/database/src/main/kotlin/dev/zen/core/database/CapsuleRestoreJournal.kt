package dev.zen.core.database

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * Crash journal for a brass-capsule restore. The live database and memo folder are copied here
 * before either is replaced. The phase name is the only record of how far replacement got.
 * A failure before any live byte is replaced must not touch the open database.
 */
object CapsuleRestoreJournal {
    private const val ROOT = "capsule-restore"
    const val BACKED_UP = "backed-up"
    const val REPLACING_DATABASE = "replacing-database"
    const val DATABASE_REPLACED = "database-replaced"
    const val REPLACING_MEMOS = "replacing-memos"
    const val MEMOS_REPLACED = "memos-replaced"

    fun root(context: Context): File = File(context.filesDir, ROOT)

    fun journal(context: Context): File = File(root(context), "journal")

    fun backupDatabase(context: Context): File = File(root(context), "zen.db")

    fun backupWal(context: Context): File = File(root(context), "zen.db-wal")

    fun backupShm(context: Context): File = File(root(context), "zen.db-shm")

    fun backupMemos(context: Context): File = File(root(context), "memos")

    fun phase(context: Context): String? {
        val file = journal(context)
        if (!file.isFile) return null
        return file.readText().trim().ifEmpty { "unknown" }
    }

    fun mark(context: Context, step: String) {
        val file = journal(context)
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { stream ->
            stream.write(step.toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
    }

    fun noteMemosAbsent(context: Context, absent: Boolean) {
        val file = File(root(context), "memos-absent")
        if (!absent) {
            file.delete()
            return
        }
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { stream ->
            stream.write(byteArrayOf(1))
            stream.fd.sync()
        }
    }

    fun memosWereAbsent(context: Context): Boolean = File(root(context), "memos-absent").isFile

    /**
     * Restores only the phases that already replaced live files.
     * [BACKED_UP] means the open database was copied and must be left alone.
     * The journal and backups stay in place when a copy fails.
     */
    fun rollbackIfNeeded(context: Context) {
        val mark = journal(context)
        if (!mark.isFile) return
        val step = mark.readText().trim().ifEmpty { "unknown" }
        if (step == BACKED_UP) {
            mark.delete()
            return
        }
        val databaseOk = restoreDatabase(context)
        val memosOk = if (step == REPLACING_MEMOS || step == MEMOS_REPLACED || step == "unknown") {
            restoreMemos(context)
        } else {
            true
        }
        if (databaseOk && memosOk) mark.delete()
    }

    fun clear(context: Context) {
        root(context).deleteRecursively()
    }

    private fun restoreDatabase(context: Context): Boolean {
        val backup = backupDatabase(context)
        if (!backup.exists()) return false
        val live = context.getDatabasePath("zen.db")
        live.parentFile?.mkdirs()
        copySynced(backup, live)
        restoreSidecar(backupWal(context), File(live.path + "-wal"))
        restoreSidecar(backupShm(context), File(live.path + "-shm"))
        return true
    }

    private fun restoreMemos(context: Context): Boolean {
        val live = File(context.filesDir, "liminal_memos")
        val holding = File(context.filesDir, "liminal_memos.replacing")
        if (memosWereAbsent(context)) {
            live.deleteRecursively()
            holding.deleteRecursively()
            return true
        }
        val saved = backupMemos(context)
        if (!saved.exists()) return true
        val staged = File(context.filesDir, "liminal_memos.restore")
        staged.deleteRecursively()
        saved.copyRecursively(staged, overwrite = true)
        live.deleteRecursively()
        if (!staged.renameTo(live)) {
            staged.copyRecursively(live, overwrite = true)
            staged.deleteRecursively()
        }
        holding.deleteRecursively()
        return live.exists()
    }

    private fun restoreSidecar(backup: File, live: File) {
        if (backup.exists()) copySynced(backup, live) else live.delete()
    }

    private fun copySynced(from: File, to: File) {
        to.parentFile?.mkdirs()
        from.inputStream().use { input ->
            FileOutputStream(to).use { output ->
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
}
