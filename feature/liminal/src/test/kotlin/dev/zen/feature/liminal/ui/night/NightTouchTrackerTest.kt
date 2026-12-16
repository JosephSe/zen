package dev.zen.feature.liminal.ui.night

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.ui.night.NightTouchTracker.Action
import org.junit.Test

class NightTouchTrackerTest {
    private val tracker = NightTouchTracker(voiceEnabled = true)

    @Test
    fun oneFinger_revealNeverLeavesATap() {
        assertThat(tracker.onPointers(1, 0L)).isEqualTo(Action.NONE)
        assertThat(tracker.deadlineMs).isEqualTo(900L)
        assertThat(tracker.onTimeout(900L)).isEqualTo(Action.REVEAL)
        assertThat(tracker.onPointers(0, 2_000L)).isEqualTo(Action.NONE)
    }

    @Test
    fun twoFingers_heldFor400ms_startThenStopOnLift_withoutATap() {
        tracker.onPointers(1, 0L)
        tracker.onPointers(2, 30L)
        assertThat(tracker.deadlineMs).isEqualTo(430L)

        assertThat(tracker.onTimeout(429L)).isEqualTo(Action.NONE)
        assertThat(tracker.onTimeout(430L)).isEqualTo(Action.START_MEMO)
        assertThat(tracker.deadlineMs).isNull()

        assertThat(tracker.onPointers(0, 9_000L)).isEqualTo(Action.STOP_MEMO)
    }

    @Test
    fun twoFingers_liftedBeforeTheHold_doNothing() {
        tracker.onPointers(2, 0L)
        assertThat(tracker.onPointers(1, 399L)).isEqualTo(Action.NONE)
        assertThat(tracker.deadlineMs).isNull()
        assertThat(tracker.onPointers(0, 500L)).isEqualTo(Action.NONE)
    }

    @Test
    fun thirdPointerCancelsBeforeCommit() {
        tracker.onPointers(2, 0L)
        assertThat(tracker.onPointers(3, 450L)).isEqualTo(Action.NONE)
    }

    @Test
    fun regainingTheSecondFinger_restartsTheHoldClock() {
        tracker.onPointers(2, 0L)
        tracker.onPointers(1, 300L)
        tracker.onPointers(2, 350L)

        assertThat(tracker.deadlineMs).isEqualTo(750L)
        assertThat(tracker.onTimeout(400L)).isEqualTo(Action.NONE)
        assertThat(tracker.onTimeout(750L)).isEqualTo(Action.START_MEMO)
    }

    @Test
    fun whileRecording_liftingOneFinger_keepsRecording_untilAllLift() {
        tracker.onPointers(2, 0L)
        tracker.onTimeout(400L)

        assertThat(tracker.onPointers(1, 5_000L)).isEqualTo(Action.NONE)
        assertThat(tracker.onPointers(2, 6_000L)).isEqualTo(Action.NONE)
        assertThat(tracker.onPointers(0, 7_000L)).isEqualTo(Action.STOP_MEMO)

        // The next gesture starts clean.
        tracker.onPointers(1, 8_000L)
        assertThat(tracker.onPointers(0, 8_100L)).isEqualTo(Action.TAP)
    }

    @Test
    fun cancel_stopsARunningMemo_andOtherwiseDropsTheGesture() {
        tracker.onPointers(1, 0L)
        assertThat(tracker.cancel()).isEqualTo(Action.NONE)
        assertThat(tracker.onPointers(0, 100L)).isEqualTo(Action.NONE)

        tracker.onPointers(2, 1_000L)
        tracker.onTimeout(1_400L)
        assertThat(tracker.cancel()).isEqualTo(Action.STOP_MEMO)
        assertThat(tracker.onPointers(0, 2_000L)).isEqualTo(Action.NONE)
    }

    @Test
    fun voiceDisabled_twoFingerHolds_neverRecord_norTap() {
        val off = NightTouchTracker(voiceEnabled = false)
        off.onPointers(2, 0L)

        assertThat(off.deadlineMs).isNull()
        assertThat(off.onTimeout(5_000L)).isEqualTo(Action.NONE)
        assertThat(off.onPointers(0, 6_000L)).isEqualTo(Action.NONE)

        off.onPointers(1, 7_000L)
        assertThat(off.onPointers(0, 7_100L)).isEqualTo(Action.TAP)
    }
}
