package dev.zen.app

import com.google.common.truth.Truth.assertThat
import dev.zen.app.ui.home.HomeViewModel
import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.Clock
import dev.zen.core.common.ThemeMode
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.testing.FakeActivePracticeCoordinator
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.core.wrist.WristLink
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.data.SleepStageSource
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightTapKind
import dev.zen.feature.liminal.domain.SleepStageInterval
import dev.zen.feature.liminal.session.ActiveNight
import dev.zen.feature.liminal.session.LiminalController
import dev.zen.feature.liminal.session.NightStartResult
import dev.zen.feature.sequences.data.SequenceRepository
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.TapFeedback
import dev.zen.feature.sequences.session.ActiveSession
import dev.zen.feature.sequences.session.SessionController
import dev.zen.feature.sequences.session.StartResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class MainAndHomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    @Test
    fun toggleNightAmber_inDaytimePreservesAutoNightAmberAndRestoresPriorTheme() = runTest(mainDispatcherRule.testDispatcher) {
        val repo = FakeSettingsRepository(ZenSettings(theme = ThemeMode.DYNAMIC, autoNightAmber = true))
        val vm = MainViewModel(repo) { LocalTime.of(14, 0) }

        vm.toggleNightAmber(currentlyNightAmber = false)
        runCurrent()
        assertThat(repo.current.theme).isEqualTo(ThemeMode.NIGHT_AMBER)
        assertThat(repo.current.autoNightAmber).isTrue()

        vm.toggleNightAmber(currentlyNightAmber = true)
        runCurrent()
        assertThat(repo.current.theme).isEqualTo(ThemeMode.DYNAMIC)
        assertThat(repo.current.autoNightAmber).isTrue()
    }

    @Test
    fun toggleNightAmber_offDuringNightWindowDisablesAutoNightAmber() = runTest(mainDispatcherRule.testDispatcher) {
        val repo = FakeSettingsRepository(ZenSettings(theme = ThemeMode.SYSTEM, autoNightAmber = true))
        val vm = MainViewModel(repo) { LocalTime.of(22, 30) }

        vm.toggleNightAmber(currentlyNightAmber = true)
        runCurrent()
        assertThat(repo.current.theme).isEqualTo(ThemeMode.SYSTEM)
        assertThat(repo.current.autoNightAmber).isFalse()
    }

    @Test
    fun liminalNight_durablyLatchesNightSafeThroughCompletion_untilExplicitUseDaytimeLight() = runTest(mainDispatcherRule.testDispatcher) {
        val repo = FakeSettingsRepository(ZenSettings(theme = ThemeMode.DYNAMIC, autoNightAmber = true))
        val coordinator = FakeActivePracticeCoordinator(ActivePracticeType.NONE)
        val vm = MainViewModel(repo, { LocalTime.of(8, 15) }, coordinator)
        runCurrent()
        assertThat(vm.isLoaded.value).isTrue()
        assertThat(repo.current.nightSafeLatched).isFalse()

        // Starting a Liminal night durably latches Night-safe light.
        coordinator.setActive(ActivePracticeType.LIMINAL)
        runCurrent()
        assertThat(repo.current.nightSafeLatched).isTrue()

        // Ending the night past 07:00 does NOT release the latch automatically.
        coordinator.setActive(ActivePracticeType.NONE)
        runCurrent()
        assertThat(repo.current.nightSafeLatched).isTrue()

        // Explicit "Use daytime light" releases the latch while preserving Dynamic theme preference.
        vm.releaseNightSafeLatch()
        runCurrent()
        assertThat(repo.current.nightSafeLatched).isFalse()
        assertThat(repo.current.theme).isEqualTo(ThemeMode.DYNAMIC)
    }

    @Test
    fun journalSummaryDoesNotForceNightSafe() {
        assertThat(routeForcesNightSafe(onNightRoute = false, liminalActive = false)).isFalse()
        assertThat(routeForcesNightSafe(onNightRoute = true, liminalActive = false)).isTrue()
        assertThat(routeForcesNightSafe(onNightRoute = false, liminalActive = true)).isTrue()
    }

    @Test
    fun settingsViewModel_selectingNonAmberThemeReleasesNightSafeLatchAndNightAutoAmber() = runTest(mainDispatcherRule.testDispatcher) {
        val repo =
            FakeSettingsRepository(
                ZenSettings(
                    theme = ThemeMode.NIGHT_AMBER,
                    autoNightAmber = true,
                    nightSafeLatched = true,
                ),
            )
        val vm =
            dev.zen.app.ui.settings.SettingsViewModel(
                settingsRepository = repo,
                bellPlayer = FakeBellPlayer(),
                reliabilityChecker = FakeReliabilityChecker(),
            )
        runCurrent()

        vm.onThemeSelected(ThemeMode.SYSTEM, now = LocalTime.of(22, 30))
        runCurrent()

        assertThat(repo.current.theme).isEqualTo(ThemeMode.SYSTEM)
        assertThat(repo.current.nightSafeLatched).isFalse()
        assertThat(repo.current.autoNightAmber).isFalse()
    }

    @Test
    fun homeViewModel_doesNotPollClockWhileIdle_andStopTotemPreviewDoesNotStopOtherBells() = runTest(mainDispatcherRule.testDispatcher) {
        val coordinator = FakeActivePracticeCoordinator(ActivePracticeType.NONE)
        val settings = FakeSettingsRepository()
        val bells = FakeBellPlayer()
        val clock = CountingClock()
        val vm =
            HomeViewModel(
                activePracticeCoordinator = coordinator,
                settingsRepository = settings,
                reliabilityChecker = FakeReliabilityChecker(),
                sequenceRepository = StubSequenceRepository(),
                sessionController = StubSessionController(),
                acousticProfileRepository = StubAcousticProfileRepository(listOf(AcousticProfile(id = 1L, name = "Pillow"))),
                liminalController = StubLiminalController(),
                totemAudition = TotemAudition(bells),
                wristLink = StubWristLink(),
                sleepStageSource = StubSleepStageSource(),
                clock = clock,
            )

        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        advanceTimeBy(5_000L)
        runCurrent()
        assertThat(clock.elapsedCalls).isEqualTo(0)

        vm.previewTotem()
        runCurrent()
        assertThat(vm.uiState.value.previewingTotem).isTrue()
        assertThat(bells.played).hasSize(1)

        // Simulate another active bell starting, then Hub disposing / stopping its preview.
        val sessionBell = bells.launch(BellCue("bowl_soft"), BellPlaybackSettings(output = AudioOutput.ALARM))
        vm.stopTotemPreview()
        runCurrent()

        assertThat(bells.stopCount).isEqualTo(0)
        assertThat(sessionBell.isActive).isTrue()
        assertThat(vm.uiState.value.previewingTotem).isFalse()
        job.cancel()
    }

    private class CountingClock : Clock {
        var elapsedCalls = 0
            private set

        override fun elapsedRealtime(): Long {
            elapsedCalls++
            return 10_000L
        }

        override fun currentTimeMillis(): Long = 1_700_000_000_000L

        override fun zoneId(): ZoneId = ZoneId.of("UTC")
    }

    private class StubSequenceRepository : SequenceRepository {
        override fun observeSequences(): Flow<List<MeditationSequence>> = flowOf(emptyList())

        override suspend fun getSequence(id: SequenceId): MeditationSequence? = null

        override suspend fun save(sequence: MeditationSequence): MeditationSequence = sequence

        override suspend fun saveAllNew(sequences: List<MeditationSequence>) = Unit

        override suspend fun rename(id: SequenceId, name: String) = Unit

        override suspend fun duplicate(id: SequenceId, copySuffix: String): SequenceId? = null

        override suspend fun delete(id: SequenceId): MeditationSequence? = null

        override suspend fun restore(sequence: MeditationSequence) = Unit

        override suspend fun count(): Int = 0
    }

    private class StubSessionController : SessionController {
        override val session: StateFlow<ActiveSession?> = MutableStateFlow(null)

        override suspend fun start(sequenceId: SequenceId, depth: SadhanaDepth): StartResult = StartResult.NOT_FOUND

        override suspend fun pause() = Unit

        override suspend fun resume() = Unit

        override suspend fun skip() = Unit

        override suspend fun end() = Unit

        override suspend fun recordCountTap(feelOnPhone: Boolean): TapFeedback? = null

        override suspend fun onAlarm(token: String, sequenceNumber: Int) = Unit

        override suspend fun restoreIfNeeded() = Unit

        override fun dismissFinished() = Unit
    }

    private class StubAcousticProfileRepository(initial: List<AcousticProfile>) : AcousticProfileRepository {
        private val flow = MutableStateFlow(initial)

        override fun observeProfiles(): Flow<List<AcousticProfile>> = flow

        override fun observeProfile(id: Long): Flow<AcousticProfile?> = flowOf(flow.value.firstOrNull { it.id == id })

        override suspend fun create(name: String): Long = 0L

        override suspend fun update(profile: AcousticProfile) = Unit

        override suspend fun saveCalibration(id: Long, whisperFloorDb: Float, streamStep: Int, fingerprint: String?) = Unit

        override suspend fun saveBandRms(id: Long, rmsDbfs: Float) = Unit

        override suspend fun delete(id: Long) = Unit
    }

    private class StubLiminalController : LiminalController {
        override val night: StateFlow<ActiveNight?> = MutableStateFlow(null)
        override val recordingMemo: StateFlow<Boolean> = MutableStateFlow(false)

        override suspend fun start(config: LiminalConfig): NightStartResult = NightStartResult.BUSY

        override suspend fun tap(feelOnPhone: Boolean): NightTapKind = NightTapKind.IGNORED

        override suspend fun startVoiceMemo(): Boolean = false

        override suspend fun stopVoiceMemo() = Unit

        override suspend fun end() = Unit

        override suspend fun onAlarm(token: String, sequenceNumber: Int) = Unit

        override suspend fun restoreIfNeeded() = Unit

        override fun dismissFinished() = Unit
    }

    private class StubWristLink : WristLink {
        override suspend fun reachable(): Boolean = false

        override suspend fun send(path: String, payload: ByteArray): Boolean = false

        override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean = false
    }

    private class StubSleepStageSource : SleepStageSource {
        override fun access(): HealthAccess = HealthAccess.UNAVAILABLE

        override suspend fun stages(fromWall: Long, toWall: Long): List<SleepStageInterval> = emptyList()
    }
}
