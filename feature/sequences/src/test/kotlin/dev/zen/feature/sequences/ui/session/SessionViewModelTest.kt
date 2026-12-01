package dev.zen.feature.sequences.ui.session

import android.view.KeyEvent
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.sequences.session.SessionKeyRouter
import dev.zen.feature.sequences.session.SessionPhase
import dev.zen.feature.sequences.testing.FakeSessionController
import dev.zen.feature.sequences.testing.SessionFixtures.count
import dev.zen.feature.sequences.testing.SessionFixtures.plan
import dev.zen.feature.sequences.testing.SessionFixtures.timed
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = FakeClock()
    private val controller = FakeSessionController(clock)
    private val haptics = FakeHapticCuePlayer()
    private val router = SessionKeyRouter()
    private val bells = FakeBellPlayer()
    private val settings = FakeSettingsRepository(ZenSettings(dimAfterSeconds = 15, zeroPhotonVeil = true))

    private fun viewModel() = SessionViewModel(controller, settings, clock, haptics, router, bells)

    private fun TestScope.collect(vm: SessionViewModel) {
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
    }

    @Test
    fun init_restoresThenReportsNoSessionSoTheScreenCanLeave() = runTest {
        val vm = viewModel()
        collect(vm)
        assertThat(controller.calls).contains("restore")
        assertThat(vm.uiState.value.loaded).isTrue()
        assertThat(vm.uiState.value.model).isNull()
    }

    @Test
    fun state_tracksTheSessionAndTicksTheCountdown() = runTest {
        controller.begin(plan(timed(2.minutes)))
        val vm = viewModel()
        collect(vm)
        val first = vm.uiState.value
        assertThat(first.model?.phase).isEqualTo(SessionPhase.TIMED)
        assertThat(first.model?.remainingMs).isEqualTo(120_000L)
        assertThat(first.dimAfterSeconds).isEqualTo(15)
        assertThat(first.veilEnabled).isTrue()

        clock.advanceByMillis(30_000)
        advanceTimeBy(300)
        assertThat(vm.uiState.value.model?.remainingMs).isEqualTo(90_000L)
    }

    @Test
    fun togglePause_pausesThenResumes() = runTest {
        controller.begin(plan(timed(2.minutes)))
        val vm = viewModel()
        collect(vm)
        vm.togglePause()
        runCurrent()
        assertThat(controller.session.value?.runtime?.isPaused).isTrue()
        vm.togglePause()
        runCurrent()
        assertThat(controller.calls).containsAtLeast("pause", "resume").inOrder()
        assertThat(controller.session.value?.runtime?.isPaused).isFalse()
    }

    @Test
    fun skipAndEnd_delegateToController() = runTest {
        controller.begin(plan(timed(1.minutes), timed(1.minutes)))
        val vm = viewModel()
        vm.skip()
        vm.end()
        runCurrent()
        assertThat(controller.calls).containsAtLeast("skip", "end").inOrder()
        assertThat(controller.session.value?.runtime?.isFinished).isTrue()
    }

    @Test
    fun volumeDown_countsOnlyInARunningCountStage() = runTest {
        controller.begin(plan(count(5), timed(1.minutes)))
        val vm = viewModel()
        vm.attachVolumeKey()

        assertThat(router.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, 0)).isTrue()
        assertThat(router.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_UP, 0)).isTrue()
        runCurrent()
        assertThat(controller.calls.count { it == "tap" }).isEqualTo(1)

        vm.togglePause()
        runCurrent()
        assertThat(vm.onVolumeDown()).isFalse()

        vm.detachVolumeKey()
        assertThat(router.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, 0)).isFalse()
    }

    @Test
    fun volumeDown_isLeftToTheSystemInTimedStages() = runTest {
        controller.begin(plan(timed(1.minutes)))
        val vm = viewModel()
        assertThat(vm.onVolumeDown()).isFalse()
        runCurrent()
        assertThat(controller.calls).doesNotContain("tap")
    }

    @Test
    fun holdGestures_driveTheHoldRampHaptic() {
        val vm = viewModel()
        vm.onHoldStart()
        vm.onHoldCancel()
        assertThat(haptics.calls).containsExactly("hold", "cancel").inOrder()
    }

    @Test
    fun aMutedBellStream_isReportedDuringTheSit() = runTest {
        controller.begin(plan(timed(2.minutes)))
        bells.mutedOutputs.value = setOf(AudioOutput.ALARM)
        val vm = viewModel()
        collect(vm)
        assertThat(vm.uiState.value.mutedOutput).isEqualTo(AudioOutput.ALARM)

        bells.mutedOutputs.value = emptySet()
        runCurrent()
        assertThat(vm.uiState.value.mutedOutput).isNull()
    }
}
