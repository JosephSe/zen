package dev.zen.feature.liminal.session

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.ZenDatabase
import dev.zen.core.datastore.ActiveLiminalDataStore
import dev.zen.core.datastore.ActiveLiminalSnapshot
import dev.zen.core.testing.FakeActivePracticeCoordinator
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.data.NightHistoryRepositoryImpl
import dev.zen.feature.liminal.data.VoiceMemoStore
import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightTapKind
import dev.zen.feature.liminal.domain.NightstandPassthroughGate
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.testing.FakeAcousticProfileRepository
import dev.zen.feature.liminal.testing.FakeSleepStageSource
import dev.zen.feature.liminal.testing.FakeVoiceMemoPlayer
import dev.zen.feature.liminal.testing.FakeVoiceMemoRecorder
import dev.zen.feature.liminal.testing.FakeWristLink
import dev.zen.feature.liminal.ui.summary.NightSummaryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * L3 acceptance: a blind bookmark during a Ghost Chime window logs the event, withholds the rest of
 * that window's ladder, and the Morning Summary highlights the chime that preceded it.
 */
@RunWith(AndroidJUnit4::class)
class BookmarkToMorningSummaryTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Alarms : LiminalAlarms {
        var armed: Triple<String, Int, Long>? = null

        override fun schedule(token: String, sequenceNumber: Int, triggerAtElapsed: Long) {
            armed = Triple(token, sequenceNumber, triggerAtElapsed)
        }

        override fun cancel() {
            armed = null
        }
    }

    private class Snapshots : ActiveLiminalDataStore {
        private val state = MutableStateFlow<ActiveLiminalSnapshot?>(null)
        override val snapshot: Flow<ActiveLiminalSnapshot?> = state

        override suspend fun get() = state.value

        override suspend fun save(snapshot: ActiveLiminalSnapshot) {
            state.value = snapshot
        }

        override suspend fun clear() {
            state.value = null
        }
    }

    private lateinit var db: ZenDatabase
    private val clock = FakeClock(initialElapsedRealtimeMs = 5_000_000L, initialWallTimeMillis = 1_700_000_000_000L)
    private val alarms = Alarms()
    private val profiles = FakeAcousticProfileRepository()

    @get:Rule
    val tmp = TemporaryFolder()
    private val memos by lazy { VoiceMemoStore(tmp.newFolder(VoiceMemoStore.DIR)) }

    @Before
    fun setUp() {
        db =
            Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), ZenDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun bookmarkWithholdsTheWindowsLadderAndTheSummaryHighlightsTheChime() = runTest {
        val controller =
            LiminalControllerImpl(
                clock = clock,
                liminalDao = db.liminalDao(),
                snapshots = Snapshots(),
                alarms = alarms,
                bellPlayer = FakeBellPlayer(),
                haptics = FakeHapticCuePlayer(),
                coordinator = FakeActivePracticeCoordinator(),
                serviceLauncher = {},
                bootCountProvider = { 1 },
                gates = { NightstandPassthroughGate },
                memos = memos,
                recorder = FakeVoiceMemoRecorder(),
                wrist = FakeWristLink(reachable = false),
                appScope = backgroundScope,
            )
        val profile = profiles.get(1L)
        controller.start(LiminalConfig(profile = profile, ladderPulsesPerWindow = 3, runBedtimeConditioning = false, placementMode = PlacementMode.NIGHTSTAND))

        // Gate end + first Ghost Chime pulse share one alarm.
        val (token, seq, at) = alarms.armed ?: error("no alarm")
        clock.advanceByMillis(at - clock.elapsedRealtime())
        controller.onAlarm(token, seq)
        testScheduler.runCurrent()
        val chimeAt = clock.currentTimeMillis()

        clock.advanceByMillis(30_000L)
        assertThat(controller.tap()).isEqualTo(NightTapKind.BOOKMARKED)
        val runtime = controller.night.value?.runtime ?: error("no night")
        assertThat(runtime.count(NightEventKind.USER_BOOKMARK)).isEqualTo(1)
        assertThat(runtime.pulsesCancelled).isEqualTo(2)
        assertThat(runtime.pendingCues.filter { it.kind == CueKind.GHOST }.map { it.windowIndex }.distinct()).containsExactly(1, 2)

        clock.advanceByMillis(60_000L)
        controller.end()

        val vm =
            NightSummaryViewModel(
                savedStateHandle = SavedStateHandle(),
                controller = controller,
                history = NightHistoryRepositoryImpl(db.liminalDao(), memos),
                profiles = profiles,
                appScope = backgroundScope,
                player = FakeVoiceMemoPlayer(),
                io = Dispatchers.Unconfined,
                sleep = FakeSleepStageSource(),
            )
        backgroundScope.launch { vm.uiState.collect {} }
        val state = vm.uiState.first { !it.loading }

        assertThat(state.record?.bookmarksCount).isEqualTo(1)
        val spot = state.sweetSpots.single()
        assertThat(spot.cue.atWall).isEqualTo(chimeAt)
        assertThat(spot.cue.windowIndex).isEqualTo(0)
        assertThat(spot.cue.pulseIndex).isEqualTo(0)
        assertThat(spot.leadMs).isEqualTo(30_000L)
        assertThat(state.profile?.id).isEqualTo(1L)
    }
}
