package dev.zen.feature.liminal.ui.summary

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.testing.FakeAcousticProfileRepository
import dev.zen.feature.liminal.testing.FakeLiminalController
import dev.zen.feature.liminal.testing.FakeNightHistoryRepository
import dev.zen.feature.liminal.testing.NightFixtures.WALL0
import dev.zen.feature.liminal.testing.NightFixtures.bookmark
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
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
class NightSummaryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val clock = FakeClock(initialElapsedRealtimeMs = 1_000_000L, initialWallTimeMillis = WALL0)
    private val controller = FakeLiminalController(clock)
    private val profiles = FakeAcousticProfileRepository(listOf(AcousticProfile(id = 1L, name = "Next to Pillow (Quiet)", whisperFloorDb = -36f, cueBoostDb = 2f)))
    private val older = record(id = 1L, startedWall = WALL0 - 86_400_000L)
    private val lucid = record(id = 2L, events = listOf(chime(300, -34f), chime(301, -32.5f, pulse = 1), bookmark(304)))
    private val history = FakeNightHistoryRepository(listOf(lucid, older))

    private fun TestScope.viewModel(sessionId: Long = 0L): NightSummaryViewModel {
        val vm =
            NightSummaryViewModel(
                savedStateHandle = SavedStateHandle(mapOf(NightSummaryViewModel.ARG_SESSION_ID to sessionId)),
                controller = controller,
                history = history,
                profiles = profiles,
                appScope = backgroundScope,
            )
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun byId_loadsThatNightWithItsSweetSpotAndProfile() = runTest(mainDispatcherRule.testDispatcher) {
        val state = viewModel(1L).uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.record?.id).isEqualTo(1L)
        assertThat(state.sweetSpots).isEmpty()
    }

    @Test
    fun withoutAFinishedNight_showsTheNewest() = runTest(mainDispatcherRule.testDispatcher) {
        val state = viewModel().uiState.value
        assertThat(state.record?.id).isEqualTo(2L)
        assertThat(state.sweetSpots.single().cue).isEqualTo(chime(301, -32.5f, pulse = 1))
        assertThat(state.profile?.id).isEqualTo(1L)
    }

    @Test
    fun justFinishedNight_waitsForItsRowInsteadOfShowingAnOlderNight() = runTest(mainDispatcherRule.testDispatcher) {
        val config = LiminalConfig(profile = AcousticProfile(id = 1L, name = "Next to Pillow (Quiet)"))
        val startedWall = WALL0 + 999L
        controller.set(LiminalTimeline.end(LiminalTimeline.start(config, 0L, startedWall), 10L))

        val vm = viewModel()
        assertThat(vm.uiState.value.loading).isTrue()

        history.add(record(id = 3L, startedWall = startedWall))
        runCurrent()
        assertThat(vm.uiState.value.loading).isFalse()
        assertThat(vm.uiState.value.record?.id).isEqualTo(3L)

        vm.dismiss()
        assertThat(controller.night.value).isNull()
    }

    @Test
    fun adopt_setsTheProfileBoostSoItsDefaultChimeIsThatLevel() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        val spot = vm.uiState.value.sweetSpots.single()
        vm.adopt(spot)
        runCurrent()
        assertThat(profiles.get(1L).cueBoostDb).isEqualTo(3.5f)
        assertThat(profiles.get(1L).cueLevelDb).isEqualTo(-32.5f)
        assertThat(vm.uiState.value.adoptedCues).containsExactly(spot.cue.atWall)
    }

    @Test
    fun adopt_isUnavailableWhenTheProfileNoLongerExists() = runTest(mainDispatcherRule.testDispatcher) {
        history.add(record(id = 4L, profileName = "Gone", events = listOf(chime(300), bookmark(301))))
        val vm = viewModel(4L)
        assertThat(vm.uiState.value.profile).isNull()
        vm.adopt(vm.uiState.value.sweetSpots.single())
        runCurrent()
        assertThat(profiles.get(1L).cueBoostDb).isEqualTo(2f)
    }

    @Test
    fun tagsSaveAtOnceAndTheNoteAfterAPause() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(2L)
        vm.onTagToggled(NightTag.VIBRATIONS)
        runCurrent()
        assertThat(history.journalSaves.last()).isEqualTo(Triple(2L, "", setOf(NightTag.VIBRATIONS)))

        vm.onNoteChange("Rolled out")
        runCurrent()
        assertThat(vm.uiState.value.noteInput).isEqualTo("Rolled out")
        assertThat(history.journalSaves).hasSize(1)
        advanceTimeBy(NightSummaryViewModel.NOTE_SAVE_DELAY_MS + 1)
        assertThat(history.journalSaves.last()).isEqualTo(Triple(2L, "Rolled out", setOf(NightTag.VIBRATIONS)))

        vm.onTagToggled(NightTag.VIBRATIONS)
        runCurrent()
        assertThat(history.journalSaves.last()).isEqualTo(Triple(2L, "Rolled out", emptySet<NightTag>()))
    }
}
