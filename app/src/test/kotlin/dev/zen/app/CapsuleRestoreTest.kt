package dev.zen.app

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.room.RoomDatabase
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
import kotlinx.coroutines.flow.first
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
    fun committedEditDuringBackupSurvivesRollback() = runTest {
        val db = open()
        val id = exportThenEdit(db)
        val faults = ArchiveFaults(
            beforeDatabaseReplace = {
                kotlinx.coroutines.runBlocking { db.liminalDao().updateJournal(id, "late edit", "") }
                memo.writeBytes(byteArrayOf(8, 9))
            },
            beforeLiveBytes = { assertThat(db.isOpen).isFalse() },
            beforeCommit = { error("stop") },
        )
        val result = runCatching { CapsuleArchive(context, db, faults = faults).restore("correct horse".toCharArray(), archive) }
        assertThat(result.exceptionOrNull()?.message).isEqualTo("stop")
        assertReopenedNight(id, "late edit", byteArrayOf(8, 9))
    }

    @Test
    fun recordingBlocksRestoreWithoutClosingRoom() = runTest {
        val db = open()
        val lease = dev.zen.feature.liminal.data.MicrophoneLease
        try {
            val id = exportThenEdit(db)
            val archiveManager = CapsuleArchive(context, db)
            check(lease.tryAcquire())
            try {
                val result = runCatching { archiveManager.restore("correct horse".toCharArray(), archive) }
                assertThat(result.exceptionOrNull()?.message).isEqualTo("Microphone in use")
                assertThat(archiveManager.requiresRelaunch).isFalse()
                assertNight(db, id, "changed", byteArrayOf(1))
            } finally {
                lease.release()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun pendingRecoveryBlocksAnotherRestoreWithoutReplayingItOverOpenRoom() = runTest {
        val database = open()
        try {
            val night = exportThenEdit(database)
            val journal = CapsuleRestoreJournal
            journal.mark(context, journal.REPLACING_DATABASE)
            journal.backupDatabase(context).writeText("pending")
            val password = "correct horse".toCharArray()
            val result = runCatching { CapsuleArchive(context, database).restore(password, archive) }
            assertThat(result.exceptionOrNull()?.message).isEqualTo("Restore recovery pending")
            assertThat(password.all { it == '\u0000' }).isTrue()
            assertThat(journal.phase(context)).isEqualTo(journal.REPLACING_DATABASE)
            assertThat(journal.backupDatabase(context).readText()).isEqualTo("pending")
            assertNight(database, night, "changed", byteArrayOf(1))
        } finally {
            database.close()
        }
    }

    @Test
    fun incompleteMemoRecoveryKeepsBackupUntilRetrySucceeds() {
        val journal = CapsuleRestoreJournal
        journal.mark(context, journal.MEMOS_REPLACED)
        journal.backupDatabase(context).writeText("original")
        val saved = journal.backupMemos(context)
        val failure = runCatching { journal.rollbackIfNeeded(context) }
        assertThat(failure.isFailure).isTrue()
        assertThat(journal.phase(context)).isEqualTo(journal.MEMOS_REPLACED)
        assertThat(journal.backupDatabase(context).readText()).isEqualTo("original")

        saved.mkdirs()
        File(saved, memo.name).writeText("private")
        journal.rollbackIfNeeded(context)
        assertThat(memo.readText()).isEqualTo("private")
        assertThat(journal.root(context).exists()).isFalse()
    }

    @Test
    fun startupRemovesAbandonedBackupWithoutChangingLiveData() {
        val journal = CapsuleRestoreJournal
        journal.root(context).mkdirs()
        journal.backupDatabase(context).writeText("old")
        memo.parentFile!!.mkdirs()
        memo.writeText("live")
        journal.rollbackIfNeeded(context)
        assertThat(memo.readText()).isEqualTo("live")
        assertThat(journal.root(context).exists()).isFalse()
    }

    @Test
    fun noMemoDirectory() = runTest {
        val db = open()
        exportThenEdit(db)
        db.close()
        context.deleteDatabase("zen.db")
        memo.parentFile!!.deleteRecursively()
        val fresh = open()
        fresh.openHelper.writableDatabase
        val capsule = CapsuleArchive(context, fresh, faults = ArchiveFaults(beforeCommit = { error("stop") }))
        val result = runCatching { capsule.restore("correct horse".toCharArray(), archive) }
        assertThat(result.exceptionOrNull()?.message).isEqualTo("stop")
        assertThat(memo.exists()).isFalse()
        assertThat(CapsuleRestoreJournal.root(context).exists()).isFalse()
    }

    @Test
    fun writeAfterFailure() = runTest {
        val db = open()
        val id = exportThenEdit(db)
        val capsule = CapsuleArchive(context, db, faults = ArchiveFaults(beforeDatabaseReplace = { error("stop") }))
        val result = runCatching { capsule.restore("correct horse".toCharArray(), archive) }
        assertThat(result.exceptionOrNull()?.message).isEqualTo("stop")
        db.liminalDao().updateJournal(id, "new writing", "")
        db.close()
        assertReopenedNight(id, "new writing", byteArrayOf(1))
    }

    @Test
    fun journalPhaseSurvivesTheSyncAndAMarkedReplaceRollsBackOnNextOpen() = runTest {
        CapsuleRestoreJournal.mark(context, CapsuleRestoreJournal.BACKED_UP)
        assertThat(CapsuleRestoreJournal.phase(context)).isEqualTo(CapsuleRestoreJournal.BACKED_UP)
        CapsuleRestoreJournal.rollbackIfNeeded(context)
        assertThat(CapsuleRestoreJournal.root(context).exists()).isFalse()
        val database = open()
        val night = exportThenEdit(database)
        val capsule = CapsuleArchive(context, database, faults = ArchiveFaults(beforeLiveBytes = { error("die") }))
        val failed = runCatching { capsule.restore("correct horse".toCharArray(), archive) }
        assertThat(failed.exceptionOrNull()?.message).isEqualTo("die")
        assertThat(capsule.requiresRelaunch).isTrue()
        assertReopenedNight(night, "changed", byteArrayOf(1))
    }

    @Test
    fun wrongPassphraseLeavesLiveDatabaseOpenAndUnchanged() = runTest {
        val database = open()
        try {
            val night = exportThenEdit(database)
            val capsule = CapsuleArchive(context, database)
            val rejected = runCatching { capsule.restore("wrong".toCharArray(), archive) }
            assertThat(rejected.isFailure).isTrue()
            assertThat(capsule.requiresRelaunch).isFalse()
            assertNight(database, night, "changed", byteArrayOf(1))
        } finally {
            database.close()
        }
    }

    @Test
    fun failureBeforeDatabaseReplacementPreservesLatestNoteAndMemo() = runTest {
        checkRollback(expectRelaunch = false) { ArchiveFaults(beforeDatabaseReplace = it) }
    }

    @Test
    fun failureBeforeMemoReplacementPreservesLatestNoteAndMemo() = runTest {
        checkRollback { ArchiveFaults(beforeMemoReplace = it) }
    }

    @Test
    fun failureAfterBothReplacementsPreservesLatestNoteAndMemo() = runTest {
        checkRollback { ArchiveFaults(beforeCommit = it) }
    }

    @Test
    fun successfulRestoreReopensWithArchivedNoteAndMemo() = runTest {
        val database = open()
        val night = try {
            val id = exportThenEdit(database)
            CapsuleArchive(context, database).restore("correct horse".toCharArray(), archive)
            id
        } finally {
            database.close()
        }
        assertReopenedNight(night, "archived", byteArrayOf(7, 7, 7))
    }

    private val memo = File(context.filesDir, "liminal_memos/night_1.m4a")
    private val archive = Uri.fromFile(File(context.cacheDir, "round.zencapsule"))

    private suspend fun checkRollback(expectRelaunch: Boolean = true, inject: (() -> Unit) -> ArchiveFaults) {
        val database = open()
        val night = try {
            val id = exportThenEdit(database)
            var reachedFault = false
            val faults = inject {
                reachedFault = true
                error("Simulated interruption")
            }
            val capsule = CapsuleArchive(context, database, faults = faults)
            val result = runCatching { capsule.restore("correct horse".toCharArray(), archive) }
            // An unrelated error during staging must not make this test pass.
            assertThat(reachedFault).isTrue()
            assertThat(result.isFailure).isTrue()
            if (expectRelaunch) assertThat(capsule.requiresRelaunch).isTrue()
            id
        } finally {
            database.close()
        }
        assertReopenedNight(night, "changed", byteArrayOf(1))
    }

    private suspend fun assertReopenedNight(night: Long, notes: String, audio: ByteArray) {
        assertThat(CapsuleRestoreJournal.root(context).exists()).isFalse()
        val reopened = open()
        try {
            assertNight(reopened, night, notes, audio)
        } finally {
            reopened.close()
        }
    }

    private suspend fun assertNight(database: ZenDatabase, night: Long, notes: String, audio: ByteArray) {
        val dao = database.liminalDao()
        val event = dao.eventsFor(night).single()
        assertThat(event.eventDetail).isEqualTo("door")
        assertThat(event.audioMemoPath).isEqualTo(memo.name)
        assertThat(memo.readBytes()).isEqualTo(audio)
        assertThat(dao.observeSession(night).first()?.notes).isEqualTo(notes)
    }

    private suspend fun exportThenEdit(database: ZenDatabase): Long {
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
        dao.updateJournal(night, "archived", "")
        memo.parentFile!!.mkdirs()
        memo.writeBytes(byteArrayOf(7, 7, 7))
        CapsuleArchive(context, database).export("correct horse".toCharArray(), archive)

        // Keep this committed edit in the WAL. Closing Room or checkpointing here hides data loss.
        dao.updateJournal(night, "changed", "")
        memo.writeBytes(byteArrayOf(1))
        assertNight(database, night, "changed", byteArrayOf(1))
        return night
    }

    private fun open(): ZenDatabase = Room.databaseBuilder(context, ZenDatabase::class.java, "zen.db")
        .addMigrations(*ZenMigrations.ALL)
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
        .allowMainThreadQueries()
        .build()
}
