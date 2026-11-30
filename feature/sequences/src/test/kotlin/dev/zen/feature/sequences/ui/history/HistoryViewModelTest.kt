package dev.zen.feature.sequences.ui.history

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
        val vm = HistoryViewModel(repo)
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
