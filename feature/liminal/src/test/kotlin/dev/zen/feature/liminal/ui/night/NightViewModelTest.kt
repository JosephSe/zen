package dev.zen.feature.liminal.ui.night

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.Clock
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.testing.FakeLiminalController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.coroutines.CoroutineContext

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

        // The night itself refuses a conditioning tap (LiminalTimeline.tap); the screen has no guard of its own.
        vm.tap()
        runCurrent()
        assertThat(controller.night.value?.runtime?.count(NightEventKind.USER_BOOKMARK)).isEqualTo(0)

        clock.advanceByMillis(181_000L)
        controller.onAlarm("", 0)
        vm.tap()
        runCurrent()
        assertThat(controller.night.value?.runtime?.count(NightEventKind.USER_BOOKMARK)).isEqualTo(1)
    }

    /** Reads of the clock, one per screen state built. */
    private class CountingClock(
        private val inner: Clock,
    ) : Clock by inner {
        var reads = 0

        override fun elapsedRealtime(): Long {
            reads++
            return inner.elapsedRealtime()
        }
    }

    @Test
    fun theScreenTicksOnlyWhileConditioning() = runTest(mainDispatcherRule.testDispatcher) {
        controller.start(config)
        val counting = CountingClock(clock)
        val vm = NightViewModel(controller, counting, haptics, backgroundScope)
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        val countdown = vm.uiState.value.model?.conditioningRemainingMs ?: 0L
        clock.advanceByMillis(1_000L)
        advanceTimeBy(1_000L)
        runCurrent()
        assertThat(vm.uiState.value.model?.conditioningRemainingMs).isEqualTo(countdown - 1_000L)

        clock.advanceByMillis(181_000L)
        controller.onAlarm("", 0)
        runCurrent()
        assertThat(vm.uiState.value.model?.phase).isEqualTo(NightPhase.SILENCE_GATE)
        val readsAtLightsOut = counting.reads
        advanceTimeBy(60 * 60 * 1_000L)
        runCurrent()

        assertThat(counting.reads).isEqualTo(readsAtLightsOut)
        // The night still reaches the screen without a tick.
        vm.tap()
        runCurrent()
        assertThat(vm.uiState.value.model?.bookmarks).isEqualTo(1)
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
    }

    @Test
    fun aQuickStartAndStop_reachTheControllerInOrder_whateverTheDispatcherDoes() = runTest(mainDispatcherRule.testDispatcher) {
        controller.start(config.copy(runBedtimeConditioning = false, voiceRecall = true))
        // Runs the newest work first, as a busy multi-threaded dispatcher may.
        val queue = ArrayDeque<Runnable>()
        val scrambled =
            object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    queue.addLast(block)
                }
            }
        val vm = NightViewModel(controller, clock, haptics, CoroutineScope(scrambled))
        val drain = { while (queue.isNotEmpty()) queue.removeLast().run() }
        drain()

        vm.startMemo()
        vm.stopMemo()
        drain()

        assertThat(controller.recordingMemo.value).isFalse()
        assertThat(controller.memoStops).isEqualTo(1)
    }

    @Test
    fun leavingForGood_stopsTheMemo() = runTest(mainDispatcherRule.testDispatcher) {
        controller.start(config.copy(runBedtimeConditioning = false, voiceRecall = true))
        val vm = viewModel()
        val store = ViewModelStore().apply { put("night", vm) }
        vm.startMemo()
        runCurrent()

        store.clear()
        runCurrent()

        assertThat(controller.recordingMemo.value).isFalse()
    }
}
