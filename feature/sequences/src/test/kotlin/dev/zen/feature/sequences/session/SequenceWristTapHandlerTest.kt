package dev.zen.feature.sequences.session

import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import dev.zen.core.wrist.WristTapResult
import dev.zen.feature.sequences.testing.FakeSessionController
import dev.zen.feature.sequences.testing.SessionFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class SequenceWristTapHandlerTest {
    private val clock = FakeClock()
    private val controller = FakeSessionController(clock)
    private val handler = SequenceWristTapHandler(controller)

    @Test
    fun withNoSit_theTapIsLeftForOtherPractices() = runTest {
        assertThat(handler.onWristTap()).isNull()
        assertThat(controller.calls).doesNotContain("tap")
    }

    // A tap can be what wakes a phone whose process was killed: the sit is still on disk.
    @Test
    fun afterAColdStart_aWristTapRestoresTheSitFirst_andCountsTheBead() = runTest {
        controller.savedSit = SessionFixtures.plan(SessionFixtures.count(target = 108, milestone = 2, minIntervalMs = 0L))

        assertThat(handler.onWristTap()).isEqualTo(WristTapResult.BEAD)
        assertThat(controller.calls).containsExactly("restore", "tap").inOrder()
    }

    @Test
    fun duringACountStage_wristTapsAreMalaBeads_withMilestones() = runTest {
        controller.begin(SessionFixtures.plan(SessionFixtures.count(target = 108, milestone = 2, minIntervalMs = 0L)))

        assertThat(handler.onWristTap()).isEqualTo(WristTapResult.BEAD)
        clock.advanceByMillis(1_000L)
        assertThat(handler.onWristTap()).isEqualTo(WristTapResult.MILESTONE)
        assertThat(controller.tapsFeltOnPhone).containsExactly(false, false)
    }

    @Test
    fun duringATimedStage_theTapIsNotCounted_andTheWatchIsToldASitIsRunning() = runTest {
        controller.begin(SessionFixtures.plan(SessionFixtures.timed(10.minutes)))

        assertThat(handler.onWristTap()).isEqualTo(WristTapResult.NOT_COUNTED)
    }
}
