package dev.zen.feature.liminal.ui.insights

import com.google.common.truth.Truth.assertThat
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.data.PracticeLogRepository
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.PracticeSit
import dev.zen.feature.liminal.domain.RemHitRate
import dev.zen.feature.liminal.domain.SleepStage
import dev.zen.feature.liminal.domain.SleepStageInterval
import dev.zen.feature.liminal.session.LiminalController
import dev.zen.feature.liminal.testing.FakeLiminalController
import dev.zen.feature.liminal.testing.FakeNightHistoryRepository
import dev.zen.feature.liminal.testing.FakeSleepStageSource
import dev.zen.feature.liminal.testing.NightFixtures.MIN
import dev.zen.feature.liminal.testing.NightFixtures.WALL0
import dev.zen.feature.liminal.testing.NightFixtures.bookmark
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val day = 24 * 60 * MIN

    /** Night [index] days ago with a chime at +300 min and a bookmark at +304 min. */
    private fun night(index: Int, tags: Set<NightTag> = emptySet()): NightRecord {
        val shift = index * day
        val events = listOf(chime(300), bookmark(304)).map { it.copy(atWall = it.atWall - shift) }
        return record(id = index + 1L, startedWall = WALL0 - shift, events = events).copy(tags = tags)
    }

    /** Late REM from +293 min (290 min after lights-out) to +320 min of night [index]. */
    private fun rem(index: Int): SleepStageInterval {
        val start = WALL0 - index * day
        return SleepStageInterval(start + 293 * MIN, start + 320 * MIN, SleepStage.REM)
    }

    private val history = FakeNightHistoryRepository()
    private val sits = MutableStateFlow<List<PracticeSit>>(emptyList())
    private val practiceLog = PracticeLogRepository { sits }
    private val sleep = FakeSleepStageSource()
    private val settings = FakeSettingsRepository()

    private fun TestScope.viewModel(controller: LiminalController = FakeLiminalController(FakeClock())): InsightsViewModel {
        val vm = InsightsViewModel(history, practiceLog, sleep, settings, controller)
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun practice_comparesNightsWithAndWithoutAnEveningSit_withoutTouchingHealthConnect() = runTest(mainDispatcherRule.testDispatcher) {
        history.nights.value = listOf(night(0, setOf(NightTag.OBE_EXIT)), night(1))
        val sitEnd = WALL0 - 60 * MIN
        sits.value = listOf(PracticeSit(sitEnd - 40 * MIN, sitEnd, 40 * 60, 108))

        val state = viewModel().uiState.value

        assertThat(state.loading).isFalse()
        assertThat(state.nights).isEqualTo(2)
        assertThat(state.practice?.withSadhana?.obeExit).isEqualTo(1)
        assertThat(state.practice?.withoutSadhana?.nights).isEqualTo(1)
        assertThat(state.practice?.obeMedianSitMinutes).isEqualTo(40)
        assertThat(state.practice?.obeMedianBreaths).isEqualTo(108)
        assertThat(state.health).isEqualTo(HealthAccess.NOT_GRANTED)
        assertThat(state.rem).isNull()
        assertThat(sleep.reads).isEmpty()
    }

    @Test
    fun fiveSyncedNights_adviseAGate_thatOneTapApplies_andResetRestores() = runTest(mainDispatcherRule.testDispatcher) {
        history.nights.value = (0 until 5).map { night(it) }
        sleep.access = HealthAccess.GRANTED
        sleep.stages = (0 until 5).map { rem(it) }
        val vm = viewModel()

        val rem = checkNotNull(vm.uiState.value.rem)
        assertThat(rem.syncedNights).isEqualTo(5)
        assertThat(rem.hitRate).isEqualTo(RemHitRate(hits = 5, cues = 5))
        assertThat(rem.advice?.medianOnsetMs).isEqualTo(290 * MIN)
        // 290 min + 5 min lead-in.
        assertThat(vm.uiState.value.adviceGateMinutes).isEqualTo(295)
        assertThat(vm.uiState.value.adviceApplied).isFalse()
        // One read covers every night.
        assertThat(sleep.reads).hasSize(1)

        vm.tuneGate()
        runCurrent()
        assertThat(settings.current.liminalSilenceGateMinutes).isEqualTo(295)
        assertThat(vm.uiState.value.adviceApplied).isTrue()

        vm.resetGate()
        runCurrent()
        assertThat(settings.current.liminalSilenceGateMinutes).isEqualTo(0)
    }

    @Test
    fun resumingWithAccessAlreadyGranted_readsTheNightsAgain() = runTest(mainDispatcherRule.testDispatcher) {
        history.nights.value = (0 until 5).map { night(it) }
        sleep.access = HealthAccess.GRANTED
        sleep.stages = (0 until 3).map { rem(it) }
        val vm = viewModel()
        assertThat(vm.uiState.value.rem?.syncedNights).isEqualTo(3)

        sleep.stages = (0 until 5).map { rem(it) }
        vm.refreshHealth()
        runCurrent()

        assertThat(sleep.reads).hasSize(2)
        assertThat(vm.uiState.value.rem?.syncedNights).isEqualTo(5)
    }

    @Test
    fun fewerThanFiveSyncedNights_giveTheHitRateButNoAdvice() = runTest(mainDispatcherRule.testDispatcher) {
        history.nights.value = (0 until 5).map { night(it) }
        sleep.access = HealthAccess.GRANTED
        sleep.stages = (0 until 3).map { rem(it) }
        val vm = viewModel()

        val rem = checkNotNull(vm.uiState.value.rem)
        assertThat(rem.syncedNights).isEqualTo(3)
        assertThat(rem.advice).isNull()
        assertThat(vm.uiState.value.adviceGateMinutes).isNull()
        vm.tuneGate()
        runCurrent()
        assertThat(settings.current.liminalSilenceGateMinutes).isEqualTo(0)
    }

    @Test
    fun tuneGate_leavesAnArmedNightAlone() = runTest(mainDispatcherRule.testDispatcher) {
        history.nights.value = (0 until 5).map { night(it) }
        sleep.access = HealthAccess.GRANTED
        sleep.stages = (0 until 5).map { rem(it) }
        val controller = FakeLiminalController(FakeClock())
        controller.start(LiminalConfig(profile = AcousticProfile(id = 1L, name = "Pillow", whisperFloorDb = -36f, cueBoostDb = 2f)))
        val vm = viewModel(controller)
        assertThat(vm.uiState.value.nightArmed).isTrue()
        assertThat(vm.uiState.value.adviceGateMinutes).isEqualTo(295)
        vm.tuneGate()
        runCurrent()
        assertThat(settings.current.liminalSilenceGateMinutes).isEqualTo(0)
    }

    @Test
    fun allowingHealthConnect_readsTheStages_andARefusalPointsToSettings() = runTest(mainDispatcherRule.testDispatcher) {
        history.nights.value = listOf(night(0))
        sleep.stages = listOf(rem(0))
        val vm = viewModel()

        vm.onHealthPermissionResult(granted = false)
        runCurrent()
        assertThat(vm.uiState.value.healthDenied).isTrue()
        assertThat(vm.uiState.value.rem).isNull()

        sleep.access = HealthAccess.GRANTED
        vm.onHealthPermissionResult(granted = true)
        runCurrent()
        assertThat(vm.uiState.value.healthDenied).isFalse()
        assertThat(vm.uiState.value.rem?.syncedNights).isEqualTo(1)
    }

    @Test
    fun aTunedGate_isShownFromSettings() = runTest(mainDispatcherRule.testDispatcher) {
        settings.update { ZenSettings(liminalSilenceGateMinutes = 300) }
        assertThat(viewModel().uiState.value.tunedGateMinutes).isEqualTo(300)
    }

    @Test
    fun whenNewestNightHasNoWearableStages_remOverviewPairsSyncedNightWithItsStages() = runTest(mainDispatcherRule.testDispatcher) {
        val newestUnsynced = night(0)
        val olderSynced = night(1)
        history.nights.value = listOf(newestUnsynced, olderSynced)
        sleep.access = HealthAccess.GRANTED
        sleep.stages = listOf(rem(1))

        val vm = viewModel()
        val rem = checkNotNull(vm.uiState.value.rem)

        assertThat(vm.uiState.value.latestNight?.id).isEqualTo(newestUnsynced.id)
        assertThat(rem.latestSyncedNight?.id).isEqualTo(olderSynced.id)
        assertThat(rem.latestSyncedStages).containsExactly(rem(1))
    }
}
