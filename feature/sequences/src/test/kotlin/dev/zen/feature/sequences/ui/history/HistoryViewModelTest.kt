package dev.zen.feature.sequences.ui.history

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.sequences.data.toRecord
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.testing.FakeSessionHistoryRepository
import dev.zen.feature.sequences.testing.SessionFixtures.record
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun history_listsNewestFirstWithTotals() = runTest {
        val repo = FakeSessionHistoryRepository(listOf(record(3L, 120_000L), record(2L, 60_000L)))
        val vm = HistoryViewModel(repo, backgroundScope)
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        val state = vm.uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.records.map { it.id }).containsExactly(3L, 2L).inOrder()
        assertThat(state.sitCount).isEqualTo(2)
        assertThat(state.totalMeditatedMs).isEqualTo(180_000L)

        repo.records.value = emptyList()
        runCurrent()
        assertThat(vm.uiState.value.records).isEmpty()
        assertThat(vm.uiState.value.loading).isFalse()
    }

    private fun TestScope.started(repo: FakeSessionHistoryRepository): HistoryViewModel {
        val vm = HistoryViewModel(repo, backgroundScope)
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun delete_hidesTheSitAtOnce_dropsItFromTheTotals_andWaitsForTheSnackbar() = runTest {
        val repo = FakeSessionHistoryRepository(listOf(record(3L, 120_000L), record(2L, 60_000L)))
        val vm = started(repo)

        vm.delete(3L)
        runCurrent()

        val state = vm.uiState.value
        assertThat(state.records.map { it.id }).containsExactly(2L)
        assertThat(state.totalMeditatedMs).isEqualTo(60_000L)
        assertThat(state.pendingDelete?.id).isEqualTo(3L)
        assertThat(repo.deleted).isEmpty()
    }

    @Test
    fun undoDelete_bringsTheSitBack_andDeletesNothing() = runTest {
        val repo = FakeSessionHistoryRepository(listOf(record(3L), record(2L)))
        val vm = started(repo)
        vm.delete(3L)

        vm.undoDelete(3L)
        runCurrent()

        assertThat(vm.uiState.value.records.map { it.id }).containsExactly(3L, 2L).inOrder()
        assertThat(vm.uiState.value.pendingDelete).isNull()
        assertThat(repo.deleted).isEmpty()
    }

    @Test
    fun commitDelete_deletesTheSit_afterTheSnackbarGoesAway() = runTest {
        val repo = FakeSessionHistoryRepository(listOf(record(3L), record(2L)))
        val vm = started(repo)
        vm.delete(3L)

        vm.commitDelete(3L)
        runCurrent()

        assertThat(repo.deleted).containsExactly(3L)
        assertThat(vm.uiState.value.records.map { it.id }).containsExactly(2L)
        assertThat(vm.uiState.value.pendingDelete).isNull()
    }

    @Test
    fun aSecondDelete_commitsTheFirst_whoseSnackbarCanNoLongerTouchTheSecond() = runTest {
        val repo = FakeSessionHistoryRepository(listOf(record(3L), record(2L), record(1L)))
        val vm = started(repo)
        vm.delete(3L)
        vm.delete(2L)
        runCurrent()
        assertThat(repo.deleted).containsExactly(3L)

        // Late results from the first sit's snackbar.
        vm.undoDelete(3L)
        vm.commitDelete(3L)
        runCurrent()

        assertThat(repo.deleted).containsExactly(3L)
        assertThat(vm.uiState.value.pendingDelete?.id).isEqualTo(2L)
        assertThat(vm.uiState.value.records.map { it.id }).containsExactly(1L)
    }

    @Test
    fun leavingTheScreen_withAnUndoStillOffered_deletesTheSit() = runTest {
        val repo = FakeSessionHistoryRepository(listOf(record(3L), record(2L)))
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(store, viewModelFactory { initializer { HistoryViewModel(repo, backgroundScope) } })[HistoryViewModel::class]
        vm.delete(3L)

        store.clear()
        runCurrent()

        assertThat(repo.deleted).containsExactly(3L)
    }

    @Test
    fun logRows_mapToRecords() {
        val row =
            SessionLogEntity(
                id = 5L,
                sequenceId = null,
                sequenceName = "Kriya",
                startedAt = 1_000L,
                endedAt = 2_000L,
                plannedSeconds = 900,
                meditatedSeconds = 610,
                stagesPlanned = 4,
                stagesCompleted = 3,
                stagesSkipped = 1,
                totalBreathsCounted = 24,
                outcome = "ENDED_EARLY",
                stagesJson = "{}",
            )
        val mapped = row.toRecord()
        assertThat(mapped.sequenceId).isNull()
        assertThat(mapped.meditatedMs).isEqualTo(610_000L)
        assertThat(mapped.plannedMs).isEqualTo(900_000L)
        assertThat(mapped.outcome).isEqualTo(SessionOutcome.ENDED_EARLY)
        assertThat(mapped.totalBreathsCounted).isEqualTo(24)

        assertThat(row.copy(outcome = "GARBAGE").toRecord().outcome).isEqualTo(SessionOutcome.INTERRUPTED)
        assertThat(row.copy(sequenceId = 9L).toRecord().sequenceId).isEqualTo(SequenceId(9L))
    }
}
