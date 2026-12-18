package dev.zen.feature.liminal.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.database.ZenDatabase
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.PlacementMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NightHistoryRepositoryTest {
    @Test
    fun deletingTheSitAfterLoggingRemovesProvenanceWithoutChangingSoundOrRecall() = runTest {
        val sit = SessionLogEntity(
            sequenceId = null, sequenceName = "Evening", startedAt = 100L, endedAt = 200L,
            plannedSeconds = 60, meditatedSeconds = 60, stagesPlanned = 1, stagesCompleted = 1,
            outcome = "COMPLETED", stagesJson = "[]", practiceToken = "source",
        )
        val bowl = ResonanceCatalog.bowls.first()
        db.sessionLogDao().finish(sit, bowl.encode())
        val link = requireNotNull(db.liminalDao().link("source"))
        assertThat(link.eligible(199L)).isFalse()
        assertThat(link.eligible(200L)).isTrue()
        assertThat(link.eligible(200L + 8 * 3_600_000L)).isFalse()
        val night = LiminalSessionEntity(
            mode = "PASSIVE_TLR", placementMode = "NIGHTSTAND", profileName = "Bedside",
            totemSoundId = bowl.soundId, startedAt = 300L, endedAt = 400L,
            conditioningCompleted = false, cuesFired = 1, cuesDeferred = 0, bookmarksCount = 0,
            outcome = "COMPLETED", notes = "raw recall", bridgeDescriptorJson = bowl.encode(),
            bridgeSourceSessionId = link.sourceSessionId,
        )
        val id = db.liminalDao().insertSessionWithEvents(night, emptyList())
        assertThat(repo.observeNight(id).first()?.bridgeSitStart).isEqualTo(100L)
        repo.familiar(id, true)
        db.sessionLogDao().deleteById(requireNotNull(link.sourceSessionId))
        val after = requireNotNull(repo.observeNight(id).first())
        assertThat(after.bridgeSitStart).isNull()
        assertThat(after.carried).isTrue()
        assertThat(after.totemSoundId).isEqualTo(bowl.soundId)
        assertThat(after.familiar).isTrue()
        assertThat(after.notes).isEqualTo("raw recall")
    }

    private lateinit var db: ZenDatabase
    private lateinit var repo: NightHistoryRepositoryImpl

    @get:Rule
    val tmp = TemporaryFolder()
    private lateinit var memos: VoiceMemoStore

    @Before
    fun setUp() {
        memos = VoiceMemoStore(tmp.newFolder(VoiceMemoStore.DIR))
        db =
            Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), ZenDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        repo = NightHistoryRepositoryImpl(db.liminalDao(), memos)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun insert(startedAt: Long, mode: String = "WBTB_CANWILD", outcome: String = "CANCELLED"): Long = db.liminalDao().insertSessionWithEvents(
        LiminalSessionEntity(
            mode = mode,
            placementMode = "NIGHTSTAND",
            profileName = "Nightstand",
            totemSoundId = "totem_distant_bowl",
            startedAt = startedAt,
            endedAt = startedAt + 1_000L,
            conditioningCompleted = false,
            cuesFired = 1,
            cuesDeferred = 0,
            bookmarksCount = 1,
            outcome = outcome,
        ),
        listOf(
            LiminalEventEntity(sessionId = 0L, kind = "USER_BOOKMARK", atWall = startedAt + 600L),
            LiminalEventEntity(sessionId = 0L, kind = "GHOST_CUE_FIRED", atWall = startedAt + 500L, levelDb = -30f, windowIndex = 0, pulseIndex = 0),
            LiminalEventEntity(sessionId = 0L, kind = "SOMETHING_NEW", atWall = startedAt + 700L),
        ),
    )

    @Test
    fun nights_mapEveryColumnNewestFirst() = runTest {
        insert(100L)
        val newest = insert(200L, mode = "PASSIVE_TLR", outcome = "COMPLETED")

        val nights = repo.observeNights().first()
        assertThat(nights.map { it.id }).containsExactly(newest, newest - 1).inOrder()
        val night = nights.last()
        assertThat(night.mode).isEqualTo(LiminalMode.WBTB_CANWILD)
        assertThat(night.placementMode).isEqualTo(PlacementMode.NIGHTSTAND)
        assertThat(night.outcome).isEqualTo(NightOutcome.CANCELLED)
        assertThat(night.events).isEmpty()
        assertThat(repo.latestId()).isEqualTo(newest)
    }

    @Test
    fun oneNight_hasItsEventsInTimeOrderAndSkipsUnknownKinds() = runTest {
        val id = insert(100L)
        val night = repo.observeNight(id).first()
        assertThat(night?.events?.map { it.kind }).containsExactly(NightEventKind.GHOST_CUE_FIRED, NightEventKind.USER_BOOKMARK).inOrder()
        assertThat(night?.events?.first()?.levelDb).isEqualTo(-30f)
        assertThat(repo.observeNightStartedAt(100L).first()?.id).isEqualTo(id)
        assertThat(repo.observeNightStartedAt(999L).first()).isNull()
    }

    @Test
    fun journal_savesNotesAndTags() = runTest {
        val id = insert(100L)
        repo.saveJournal(id, "Floated to the ceiling", setOf(NightTag.OBE_EXIT, NightTag.VIBRATIONS))
        val night = repo.observeNight(id).first()
        assertThat(night?.notes).isEqualTo("Floated to the ceiling")
        assertThat(night?.tags).containsExactly(NightTag.VIBRATIONS, NightTag.OBE_EXIT)
        assertThat(db.liminalDao().observeSessions().first().single().tagsCsv).isEqualTo("VIBRATIONS,OBE_EXIT")
    }

    private suspend fun nightWithMemos(startedAt: Long, vararg names: String): Long = db.liminalDao().insertSessionWithEvents(
        LiminalSessionEntity(
            mode = "PASSIVE_TLR",
            placementMode = "MATTRESS_PILLOW",
            profileName = "Pillow",
            totemSoundId = "totem_theta_shimmer",
            startedAt = startedAt,
            endedAt = startedAt + 10_000L,
            conditioningCompleted = true,
            cuesFired = 0,
            cuesDeferred = 0,
            bookmarksCount = names.size,
            outcome = "COMPLETED",
        ),
        names.mapIndexed { i, name ->
            memos.fileFor(name)?.writeText("aac")
            LiminalEventEntity(sessionId = 0L, kind = "USER_BOOKMARK", atWall = startedAt + i + 1L, audioMemoPath = name)
        },
    )

    @Test
    fun deletingOneLegacyReferenceKeepsTheSharedRecording() = runTest {
        val name = "night_100_101.m4a"
        val id = nightWithMemos(100L, name, name)
        val rows = repo.observeNight(id).first()!!.voiceMemos
        repo.deleteMemo(rows.first().rowId, name)
        assertThat(repo.observeNight(id).first()!!.voiceMemos.single().rowId).isEqualTo(rows.last().rowId)
        assertThat(memos.exists(name)).isTrue()
        repo.deleteMemo(rows.last().rowId, name)
        assertThat(memos.exists(name)).isFalse()
    }

    @Test
    fun deleteMemo_removesTheFile_keepsTheBookmark_andRefreshesTheOpenNight() = runTest {
        val id = nightWithMemos(100L, "night_100_101.m4a", "night_100_102.m4a")
        assertThat(repo.observeNight(id).first()?.voiceMemos?.map { it.audioMemo }).containsExactly("night_100_101.m4a", "night_100_102.m4a").inOrder()

        repo.deleteMemo(repo.observeNight(id).first()!!.voiceMemos.first().rowId, "night_100_101.m4a")

        val night = repo.observeNight(id).first()
        assertThat(night?.bookmarks).hasSize(2)
        assertThat(night?.voiceMemos?.map { it.audioMemo }).containsExactly("night_100_102.m4a")
        assertThat(memos.exists("night_100_101.m4a")).isFalse()
        assertThat(memos.exists("night_100_102.m4a")).isTrue()
    }

    @Test
    fun deleteNight_removesItsRowsAndOnlyItsMemoFiles() = runTest {
        val gone = nightWithMemos(100L, "night_100_101.m4a")
        val kept = nightWithMemos(200L, "night_200_201.m4a")

        repo.deleteNight(gone)

        assertThat(repo.observeNight(gone).first()).isNull()
        assertThat(db.liminalDao().eventsFor(gone)).isEmpty()
        assertThat(memos.exists("night_100_101.m4a")).isFalse()
        assertThat(repo.observeNight(kept).first()?.voiceMemos).hasSize(1)
    }

    @Test
    fun aMemoWhoseFileIsMissing_readsAsAPlainBookmark() = runTest {
        val id = nightWithMemos(100L, "night_100_101.m4a")
        memos.delete("night_100_101.m4a")

        val night = repo.observeNight(id).first()

        assertThat(night?.bookmarks).hasSize(1)
        assertThat(night?.voiceMemos).isEmpty()
    }
}
