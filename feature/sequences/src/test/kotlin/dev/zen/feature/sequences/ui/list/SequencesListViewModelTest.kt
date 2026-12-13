package dev.zen.feature.sequences.ui.list

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.sequences.data.SequenceTemplates
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.testing.FakeSequenceRepository
import dev.zen.feature.sequences.testing.FakeSessionController
import dev.zen.feature.sequences.testing.SessionFixtures
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class SequencesListViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeSequenceRepository()
    private val settings = FakeSettingsRepository(ZenSettings(audioOutput = AudioOutput.ALARM))
    private val bells = FakeBellPlayer()
    private val sessions = FakeSessionController(FakeClock())

    @Test
    fun cards_showSummaryAndOneSegmentPerStage() = runTest {
        repository.save(SequenceTemplates.kriyaSadhana())
        val viewModel = SequencesListViewModel(repository, settings, bells, sessions)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val card = viewModel.uiState.value.cards.single()
        assertThat(card.name).isEqualTo("Kriya Sadhana")
        assertThat(card.summary.label()).isEqualTo("~46 min + Open")
        assertThat(card.segments).hasSize(6)
        assertThat(card.segments.all { it.weight >= 30f }).isTrue()
        // Start sheet previews: 2 + 1.5 + 6.5 + 6 + 3.5 + 10 min at Short, the saved sit at Daily.
        assertThat(card.depthPreviews.map { it.depth }).containsExactly(SadhanaDepth.SHORT, SadhanaDepth.DAILY, SadhanaDepth.DEEP).inOrder()
        assertThat(card.depthPreviews.map { it.summary.label() }).containsExactly("~30 min + Open", "~46 min + Open", "~1 h 13 min + Open").inOrder()
        assertThat(card.depthPreviews[1].changes).isEmpty()
    }

    @Test
    fun deleteThenUndo_restoresSequence() = runTest {
        val saved = repository.save(SequenceTemplates.quickCalm())
        val viewModel = SequencesListViewModel(repository, settings, bells, sessions)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.delete(saved.id)
        assertThat(viewModel.uiState.value.cards).isEmpty()
        assertThat(viewModel.uiState.value.recentlyDeleted).isEqualTo(DeletedSequence(saved.id.value, "Quick Calm"))

        viewModel.undoDelete(saved.id.value)
        assertThat(viewModel.uiState.value.cards.map { it.id }).containsExactly(saved.id)
        assertThat(viewModel.uiState.value.recentlyDeleted).isNull()
    }

    @Test
    fun duplicateAndRename() = runTest {
        val saved = repository.save(SequenceTemplates.classicSit())
        val viewModel = SequencesListViewModel(repository, settings, bells, sessions)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.duplicate(saved.id, " (copy)")
        viewModel.rename(saved.id, "   ")
        viewModel.rename(saved.id, "Morning")

        assertThat(viewModel.uiState.value.cards.map { it.name }).containsExactly("Morning", "Classic Sit (copy)").inOrder()
    }

    // The bells of a sit on a muted stream are silent; the list is where a sit starts.
    @Test
    fun aMutedBellStream_isShownBeforeASitStarts_andClearsWhenTurnedUp() = runTest {
        bells.mutedOutputs.value = setOf(AudioOutput.ALARM)
        val viewModel = SequencesListViewModel(repository, settings, bells, sessions)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertThat(viewModel.uiState.value.mutedOutput).isEqualTo(AudioOutput.ALARM)

        settings.update { it.copy(audioOutput = AudioOutput.MEDIA) }
        assertThat(viewModel.uiState.value.mutedOutput).isNull()

        bells.mutedOutputs.value = setOf(AudioOutput.MEDIA)
        assertThat(viewModel.uiState.value.mutedOutput).isEqualTo(AudioOutput.MEDIA)
    }

    // Keyed on the name, a second "Calm" deleted under the first one's snackbar got no snackbar of its own.
    @Test
    fun twoSameNamedDeletes_eachGetTheirOwnKey_andALateTimeoutLeavesTheNewerUndo() = runTest {
        val first = repository.save(SequenceTemplates.quickCalm())
        val second = repository.save(SequenceTemplates.quickCalm())
        val viewModel = SequencesListViewModel(repository, settings, bells, sessions)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.delete(first.id)
        viewModel.delete(second.id)
        assertThat(viewModel.uiState.value.recentlyDeleted?.id).isEqualTo(second.id.value)

        // The first snackbar's dismissal arrives late; it must not take the second one's Undo away.
        viewModel.onUndoDismissed(first.id.value)
        viewModel.undoDelete(first.id.value)
        assertThat(viewModel.uiState.value.recentlyDeleted?.id).isEqualTo(second.id.value)

        viewModel.undoDelete(second.id.value)
        assertThat(viewModel.uiState.value.cards.map { it.id }).containsExactly(second.id)
    }

    // Left with its snackbar cancelled, the list replayed an old Undo on return.
    @Test
    fun leavingTheList_forgetsThePendingUndo() = runTest {
        val saved = repository.save(SequenceTemplates.quickCalm())
        val viewModel = SequencesListViewModel(repository, settings, bells, sessions)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.delete(saved.id)
        viewModel.onLeave()

        assertThat(viewModel.uiState.value.recentlyDeleted).isNull()
        assertThat(viewModel.uiState.value.cards).isEmpty()
    }

    @Test
    fun aRunningSit_isOfferedToReturnTo_untilItEnds() = runTest {
        val viewModel = SequencesListViewModel(repository, settings, bells, sessions)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertThat(viewModel.uiState.value.sitRunning).isFalse()

        sessions.begin(SessionFixtures.plan(SessionFixtures.timed(10.minutes)))
        assertThat(viewModel.uiState.value.sitRunning).isTrue()

        sessions.end()
        assertThat(viewModel.uiState.value.sitRunning).isFalse()
    }

    @Test
    fun toCard_usesFinalBellOnClosingStage_andOmitsFirstLadderBowlWhenStartBellIsNull() {
        val base = SequenceTemplates.classicSit()
        val sequence =
            base.copy(
                id = SequenceId(9L),
                startBell = null,
                harmonicProgression = true,
                finalBell = Bell(soundId = "gong_temple", strikes = 3),
                stages =
                listOf(
                    base.stages.first().copy(endBell = Bell(soundId = "chime_wood", strikes = 1)),
                    base.stages.last().copy(endBell = Bell(soundId = "bowl_soft", strikes = 1)),
                ),
            )
        val stages = sequence.toCard().stagesByDepth.getValue(SadhanaDepth.DAILY)

        assertThat(stages[0].frequencyBadge).isEqualTo("Ladder bowl E♭")
        assertThat(stages[0].roleTag).isEqualTo("TIMED ARC")
        assertThat(stages[1].frequencyBadge).isEqualTo("E♭3 · 155.6Hz")
        assertThat(stages[1].detailLine).contains("3 Strikes")
        assertThat(stages[1].subNote).contains("Temple gong final bell")
    }
}
