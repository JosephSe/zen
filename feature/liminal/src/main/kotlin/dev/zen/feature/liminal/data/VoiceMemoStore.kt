package dev.zen.feature.liminal.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The private folder of dark-screen voice memos (`filesDir/liminal_memos`, plan 0003 §3). Room
 * stores only the file name; anything else is refused, so a stored name can never point outside.
 * Memos are not in backups (the backup rules only include the database and settings).
 */
class VoiceMemoStore(
    private val dir: File,
) {
    /** A new memo of the night that started at [nightStartedWall], recorded at [nowWall]. */
    fun newName(nightStartedWall: Long, nowWall: Long): String {
        var suffix = nowWall
        while (exists("night_${nightStartedWall}_$suffix.m4a")) suffix++
        return "night_${nightStartedWall}_$suffix.m4a"
    }

    /** The file for [name], creating the folder; `null` for a name this store did not make. */
    fun fileFor(name: String): File? {
        if (!NAME.matches(name)) return null
        dir.mkdirs()
        return File(dir, name)
    }

    fun exists(name: String): Boolean = NAME.matches(name) && File(dir, name).isFile

    suspend fun delete(name: String): Boolean = withContext(Dispatchers.IO) {
        NAME.matches(name) && File(dir, name).delete()
    }

    /** Deletes every memo file not in [keep] (unlinked or half-written ones); returns how many. */
    suspend fun deleteOrphans(keep: Set<String>): Int = withContext(Dispatchers.IO) {
        dir.listFiles().orEmpty().count { file -> file.isFile && file.name !in keep && file.delete() }
    }

    companion object {
        // Serializes archive swaps with deletion of both the row and its file.
        val mutations = Mutex()
        const val DIR = "liminal_memos"
        private val NAME = Regex("""night_\d+_\d+\.m4a""")
    }
}
