package dev.zen.feature.liminal.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.ZenDatabase
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.PlacementMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NightHistoryRepositoryTest {
    private lateinit var db: ZenDatabase
    private lateinit var repo: NightHistoryRepositoryImpl

    @Before
    fun setUp() {
        db =
            Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), ZenDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        repo = NightHistoryRepositoryImpl(db.liminalDao())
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
}
