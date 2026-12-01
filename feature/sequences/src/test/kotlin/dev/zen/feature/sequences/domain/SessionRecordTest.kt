package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.sequences.testing.SessionFixtures
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class SessionRecordTest {
    // The summary floored 20:34.6 to 20:34 while the history row, from the log, rounded it to 20:35.
    @Test
    fun theSummaryRecord_roundsTheTimeSatAsTheLogDoes() {
        val runtime = SessionTimeline.start(SessionFixtures.plan(SessionFixtures.timed(30.minutes)), 0L, 0L).runtime.copy(accumulatedMeditatedMs = 1_234_600L)

        assertThat(runtime.toRecord(endedWall = 0L).meditatedMs).isEqualTo(1_235_000L)
        assertThat(loggedSeconds(1_234_600L)).isEqualTo(1_235)
        assertThat(loggedSeconds(1_234_400L)).isEqualTo(1_234)
    }
}
