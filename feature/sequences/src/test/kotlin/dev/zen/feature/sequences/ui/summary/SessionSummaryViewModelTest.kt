package dev.zen.feature.sequences.ui.summary

import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.testing.FakeSessionController
import dev.zen.feature.sequences.testing.FakeSessionHistoryRepository
import dev.zen.feature.sequences.testing.SessionFixtures.count
import dev.zen.feature.sequences.testing.SessionFixtures.plan
import dev.zen.feature.sequences.testing.SessionFixtures.record
import dev.zen.feature.sequences.testing.SessionFixtures.timed
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class SessionSummaryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = FakeClock()
    private val controller = FakeSessionController(clock)
    private val history = FakeSessionHistoryRepository(listOf(record(id = 42L, meditatedMs = 600_000L)))

    @Test
    fun finishedSession_isSummarizedFromTheRuntime() = runTest {
        controller.begin(plan(count(3, minIntervalMs = 0L), timed(1.minutes)))
        repeat(3) {
            clock.advanceByMillis(1_000)
            controller.recordCountTap()
        }
        clock.advanceByMillis(20_000)
        controller.end()

        val state = SessionSummaryViewModel(controller, history, clock).uiState.value

        val summary = state.record
        assertThat(state.loading).isFalse()
        assertThat(summary?.outcome).isEqualTo(SessionOutcome.ENDED_EARLY)
        assertThat(summary?.sequenceId).isEqualTo(SequenceId(7L))
        assertThat(summary?.totalBreathsCounted).isEqualTo(3)
        assertThat(summary?.stagesCompleted).isEqualTo(1)
        assertThat(summary?.stagesPlanned).isEqualTo(2)
        assertThat(summary?.meditatedMs).isEqualTo(23_000L)
    }

    @Test
    fun repeat_keepsTheDepthOfTheFinishedSit() = runTest {
        controller.begin(plan(timed(1.minutes)).copy(depth = SadhanaDepth.DEEP))
        controller.end()

        assertThat(SessionSummaryViewModel(controller, history, clock).uiState.value.depth).isEqualTo(SadhanaDepth.DEEP)
    }

    @Test
    fun withoutAFinishedSession_fallsBackToTheNewestLogRow() = runTest {
        val state = SessionSummaryViewModel(controller, history, clock).uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.record?.id).isEqualTo(42L)
        assertThat(state.depth).isEqualTo(SadhanaDepth.DAILY)
    }

    @Test
    fun aRunningSession_isNeverSummarized() = runTest {
        controller.begin(plan(timed(1.minutes)))
        val state = SessionSummaryViewModel(controller, history, clock).uiState.value
        assertThat(state.record?.id).isEqualTo(42L)
    }

    @Test
    fun dismiss_releasesTheFinishedSession() = runTest {
        val finished = SessionTimeline.end(SessionTimeline.start(plan(timed(1.minutes)), 0L, 0L).runtime, 1_000L).runtime
        controller.set(finished)
        SessionSummaryViewModel(controller, history, clock).dismiss()
        assertThat(controller.session.value).isNull()
    }
}
