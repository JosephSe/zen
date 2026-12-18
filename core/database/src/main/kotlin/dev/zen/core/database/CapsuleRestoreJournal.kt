package dev.zen.core.database

import android.content.Context
import java.io.File

/**
 * Crash journal for a brass-capsule restore. The live database and memo folder are copied here
 * before either is replaced. If the process dies after that copy, the next open rolls both back.
 */
object CapsuleRestoreJournal {
    private const val ROOT = "capsule-restore"

    fun root(context: Context): File = File(context.filesDir, ROOT)

    fun journal(context: Context): File = File(root(context), "journal")

    fun backupDatabase(context: Context): File = File(root(context), "zen.db")

    fun backupWal(context: Context): File = File(root(context), "zen.db-wal")

    fun backupShm(context: Context): File = File(root(context), "zen.db-shm")

    fun backupMemos(context: Context): File = File(root(context), "memos")

    fun mark(context: Context, step: String) {
        val file = journal(context)
        file.parentFile?.mkdirs()
        file.writeText(step)
        file.outputStream().use { stream ->
            stream.fd.sync()
        }
    }

    /** Restores the backup when a journal is present. Does nothing when no restore was in progress. */
    fun rollbackIfNeeded(context: Context) {
        val mark = journal(context)
        if (!mark.exists()) return
        val live = context.getDatabasePath("zen.db")
        val backup = backupDatabase(context)
        if (backup.exists()) {
            live.parentFile?.mkdirs()
            backup.copyTo(live, overwrite = true)
            restoreSidecar(backupWal(context), File(live.path + "-wal"))
            restoreSidecar(backupShm(context), File(live.path + "-shm"))
        }
        val saved = backupMemos(context)
        if (saved.exists()) {
            val memos = File(context.filesDir, "liminal_memos")
            memos.deleteRecursively()
            saved.copyRecursively(memos, overwrite = true)
        }
        mark.delete()
    }

    fun clear(context: Context) {
        root(context).deleteRecursively()
    }

    private fun restoreSidecar(backup: File, live: File) {
        if (backup.exists()) backup.copyTo(live, overwrite = true) else live.delete()
    }
}
