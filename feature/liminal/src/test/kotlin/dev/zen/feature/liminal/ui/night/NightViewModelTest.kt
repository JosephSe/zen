package dev.zen.feature.liminal.ui.night

import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.testing.FakeLiminalController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NightViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val clock = FakeClock(initialElapsedRealtimeMs = 1_000_000L, initialWallTimeMillis = 1_700_000_000_000L)
    private val controller = FakeLiminalController(clock)
    private val haptics = FakeHapticCuePlayer()
    private val config = LiminalConfig(profile = AcousticProfile(id = 1L, name = "p"))

    private fun TestScope.viewModel(): NightViewModel {
        val vm = NightViewModel(controller, clock, haptics, backgroundScope)
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun withoutANight_loadsAfterRestoreWithNoModel() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        assertThat(controller.restores).isEqualTo(1)
        assertThat(vm.uiState.value.loaded).isTrue()
        assertThat(vm.uiState.value.model).isNull()
    }

    @Test
    fun tapsAreIgnoredDuringConditioningAndBookmarkAfterLightsOut() = runTest(mainDispatcherRule.testDispatcher) {
        controller.start(config)
        val vm = viewModel()
        assertThat(vm.uiState.value.model?.phase).isEqualTo(NightPhase.CONDITIONING)

        vm.tap()
        runCurrent()
        assertThat(controller.taps).isEqualTo(0)

        clock.advanceByMillis(181_000L)
        controller.onAlarm("", 0)
        vm.tap()
        runCurrent()
        assertThat(controller.taps).isEqualTo(1)
        assertThat(controller.night.value?.runtime?.count(NightEventKind.USER_BOOKMARK)).isEqualTo(1)
    }

    @Test
    fun endAndHoldHaptics_goToTheControllerAndThePlayer() = runTest(mainDispatcherRule.testDispatcher) {
        controller.start(config)
        val vm = viewModel()
        vm.onHoldStart()
        vm.onHoldCancel()
        vm.end()
        runCurrent()
        assertThat(haptics.calls).containsExactly("hold", "cancel").inOrder()
        assertThat(controller.ends).isEqualTo(1)
        assertThat(controller.night.value?.runtime?.isFinished).isTrue()
    }

    @Test
    fun memoHold_recordsUntilRelease_andTheModelShowsIt() = runTest(mainDispatcherRule.testDispatcher) {
        controller.start(config.copy(runBedtimeConditioning = false, voiceRecall = true))
        val vm = viewModel()
        assertThat(vm.uiState.value.model?.voiceRecall).isTrue()

        vm.startMemo()
        runCurrent()
        assertThat(vm.uiState.value.model?.recordingMemo).isTrue()

        vm.stopMemo()
        runCurrent()
        assertThat(vm.uiState.value.model?.recordingMemo).isFalse()
        assertThat(controller.memoStops).isEqualTo(1)

        // The cancelled ceiling never fires a second stop.
        advanceTimeBy(NightViewModel.MEMO_CEILING_MS + 1L)
        runCurrent()
        assertThat(controller.memoStops).isEqualTo(1)
    }

    @Test
    fun memoHold_stopsAtTheThreeMinuteCeiling() = runTest(mainDispatcherRule.testDispatcher) {
        controller.start(config.copy(runBedtimeConditioning = false, voiceRecall = true))
        val vm = viewModel()

        vm.startMemo()
        runCurrent()
        advanceTimeBy(NightViewModel.MEMO_CEILING_MS - 1L)
        runCurrent()
        assertThat(controller.memoStops).isEqualTo(0)
        advanceTimeBy(2L)
        runCurrent()

        assertThat(controller.memoStops).isEqualTo(1)
        assertThat(vm.uiState.value.model?.recordingMemo).isFalse()
    }

    @Test
    fun aRefusedMemo_armsNoCeiling() = runTest(mainDispatcherRule.testDispatcher) {
        controller.start(config.copy(runBedtimeConditioning = false))
        controller.memoAvailable = false
        val vm = viewModel()

        vm.startMemo()
        advanceTimeBy(NightViewModel.MEMO_CEILING_MS + 1L)
        runCurrent()

        assertThat(controller.memoStarts).isEqualTo(1)
        assertThat(controller.memoStops).isEqualTo(0)
    }
}
