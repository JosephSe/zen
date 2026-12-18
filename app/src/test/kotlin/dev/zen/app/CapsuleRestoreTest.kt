package dev.zen.app

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.app.ui.settings.ArchiveFaults
import dev.zen.app.ui.settings.CapsuleArchive
import dev.zen.core.database.CapsuleRestoreJournal
import dev.zen.core.database.ZenDatabase
import dev.zen.core.database.ZenMigrations
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CapsuleRestoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun tearDown() {
        context.getDatabasePath("zen.db").delete()
        File(context.getDatabasePath("zen.db").path + "-wal").delete()
        File(context.getDatabasePath("zen.db").path + "-shm").delete()
        File(context.filesDir, "liminal_memos").deleteRecursively()
        CapsuleRestoreJournal.clear(context)
    }

    @Test
    fun wrongPassphraseAndInterruptedReplaceKeepTheLiveNight() = runTest {
        val database = open()
        val dao = database.liminalDao()
        val night = dao.insertSessionWithEvents(
            LiminalSessionEntity(
                mode = "PASSIVE_TLR",
                placementMode = "NIGHTSTAND",
                profileName = "Bed",
                totemSoundId = "totem_theta_shimmer",
                startedAt = 20L,
                endedAt = 30L,
                conditioningCompleted = false,
                cuesFired = 0,
                cuesDeferred = 0,
                bookmarksCount = 1,
                outcome = "COMPLETED",
            ),
            listOf(LiminalEventEntity(sessionId = 0L, kind = "USER_BOOKMARK", atWall = 25L, audioMemoPath = "night_1.m4a", eventDetail = "door")),
        )
        val memo = File(File(context.filesDir, "liminal_memos").apply { mkdirs() }, "night_1.m4a")
        memo.writeBytes(byteArrayOf(7, 7, 7))
        val archive = File(context.cacheDir, "round.zencapsule")
        val capsule = CapsuleArchive(context, database)
        capsule.export("correct horse".toCharArray(), Uri.fromFile(archive))
        dao.updateJournal(night, "changed", "")
        memo.writeBytes(byteArrayOf(1))
        val rejected = runCatching { capsule.restore("wrong".toCharArray(), Uri.fromFile(archive)) }
        assertThat(rejected.isFailure).isTrue()
        assertThat(capsule.requiresRelaunch).isFalse()
        assertThat(dao.eventsFor(night).single().eventDetail).isEqualTo("door")
        assertThat(memo.readBytes()).isEqualTo(byteArrayOf(1))

        val faults = ArchiveFaults(beforeMemoReplace = { error("disk") })
        val interrupted = CapsuleArchive(context, database, faults = faults)
        val failed = runCatching { interrupted.restore("correct horse".toCharArray(), Uri.fromFile(archive)) }
        assertThat(failed.isFailure).isTrue()
        assertThat(interrupted.requiresRelaunch).isTrue()
        assertThat(CapsuleRestoreJournal.journal(context).exists()).isFalse()
        val reopened = open()
        assertThat(reopened.liminalDao().eventsFor(night).single().eventDetail).isEqualTo("door")
        assertThat(memo.readBytes()).isEqualTo(byteArrayOf(1))
        reopened.close()
        database.close()
    }

    private fun open(): ZenDatabase = Room.databaseBuilder(context, ZenDatabase::class.java, "zen.db")
        .addMigrations(*ZenMigrations.ALL)
        .allowMainThreadQueries()
        .build()
}
