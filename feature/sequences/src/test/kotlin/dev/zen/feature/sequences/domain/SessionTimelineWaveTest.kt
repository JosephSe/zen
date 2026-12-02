package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

/** `autoCountFromWave` (plan 0003 §1.2): one Kriya bead per completed Organic Pranic Wave cycle. */
class SessionTimelineWaveTest {
    private val soft = Bell("bowl_soft")
    private val final = Bell("gong_temple", strikes = 3)

    /** 8 s cycles, no holds; slows 2 % from cycle 6. */
    private val wave = PranicWaveConfig(inhaleMs = 4_000L, crownHoldMs = 0L, exhaleMs = 4_000L, rootHoldMs = 0L)

    private fun waveCount(target: Int, milestone: Int = 0, minIntervalMs: Long = 3_000L, auto: Boolean = true) = Stage(StageId.NEW, "", StageSpec.Count(target, milestone, minIntervalMs, wave = wave, autoCountFromWave = auto), soft)

    private fun plan(vararg stages: Stage) = SessionPlan(SequenceId(7L), "Kriya", stages.toList(), kotlin.time.Duration.ZERO, null, final)

    private val t0 = 1_000_000L

    private fun begin(vararg stages: Stage): SessionRuntime = SessionTimeline.start(plan(*stages), nowElapsed = t0, nowWall = 1L).runtime

    @Test
    fun autoCountStage_armsAnExactBoundaryAtTheFirstCycleEnd() {
        val rt = begin(waveCount(24))
        assertThat(SessionTimeline.nextBoundary(rt)).isEqualTo(ScheduledBoundary(t0 + 8_000L, null, BoundaryKind.WAVE_CYCLE))
    }

    @Test
    fun completedCycle_countsOneBead_andArmsTheNextCycle() {
        val rt = begin(waveCount(24))
        val result = SessionTimeline.advanceDueTransitions(rt, t0 + 8_000L)

        val cursor = result.runtime.cursor as RuntimeCursor.InStage
        assertThat(cursor.currentCount).isEqualTo(1)
        assertThat(cursor.waveCyclesCounted).isEqualTo(1)
        assertThat(result.runtime.totalBreathsCounted).isEqualTo(1)
        assertThat(result.feedback).isEqualTo(TapFeedback.Bead)
        assertThat(result.bell).isNull()
        assertThat(result.runtime.transitionSeq).isEqualTo(rt.transitionSeq + 1)
        assertThat(SessionTimeline.nextBoundary(result.runtime)?.atElapsed).isEqualTo(t0 + 16_000L)
    }

    @Test
    fun earlyDelivery_countsNothing() {
        val rt = begin(waveCount(24))
        val result = SessionTimeline.advanceDueTransitions(rt, t0 + 7_999L)
        assertThat(result.runtime).isEqualTo(rt)
        assertThat(result.feedback).isNull()
    }

    @Test
    fun milestoneCycles_giveMilestoneFeedback() {
        var rt = begin(waveCount(24, milestone = 2))
        rt = SessionTimeline.advanceDueTransitions(rt, t0 + 8_000L).runtime
        val second = SessionTimeline.advanceDueTransitions(rt, t0 + 16_000L)
        assertThat(second.feedback).isEqualTo(TapFeedback.Milestone)
    }

    @Test
    fun lastCycle_completesTheStageWithItsBell() {
        var rt = begin(waveCount(2), waveCount(5))
        rt = SessionTimeline.advanceDueTransitions(rt, t0 + 8_000L).runtime
        assertThat(SessionTimeline.nextBoundary(rt)).isEqualTo(ScheduledBoundary(t0 + 16_000L, soft, BoundaryKind.WAVE_CYCLE))

        val done = SessionTimeline.advanceDueTransitions(rt, t0 + 16_000L)
        assertThat(done.feedback).isEqualTo(TapFeedback.StageComplete)
        assertThat(done.bell).isEqualTo(soft)
        assertThat(done.runtime.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(done.runtime.completedStages).containsExactly(0)
        assertThat(done.runtime.accumulatedMeditatedMs).isEqualTo(16_000L)
        // The next stage's wave starts from its own beginning.
        assertThat(SessionTimeline.nextBoundary(done.runtime)?.atElapsed).isEqualTo(t0 + 24_000L)
    }

    @Test
    fun finalStage_endsTheSitWithTheFinalBell() {
        val rt = begin(waveCount(1))
        val done = SessionTimeline.advanceDueTransitions(rt, t0 + 8_000L)
        assertThat(done.runtime.isFinished).isTrue()
        assertThat(done.runtime.outcome).isEqualTo(SessionOutcome.COMPLETED)
        assertThat(done.bell).isEqualTo(final)
    }

    @Test
    fun manualTaps_stillCount_withoutShiftingTheWave() {
        var rt = begin(waveCount(3, minIntervalMs = 500L))
        rt = SessionTimeline.recordTap(rt, t0 + 3_000L).runtime
        assertThat((rt.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(1)
        assertThat(SessionTimeline.nextBoundary(rt)?.atElapsed).isEqualTo(t0 + 8_000L)

        rt = SessionTimeline.advanceDueTransitions(rt, t0 + 8_000L).runtime
        assertThat((rt.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(2)

        val tap = SessionTimeline.recordTap(rt, t0 + 10_000L)
        assertThat(tap.feedback).isEqualTo(TapFeedback.StageComplete)
        assertThat(tap.runtime.isFinished).isTrue()
    }

    @Test
    fun autoBead_appliesTheRefractoryGuardToAnEchoTap() {
        var rt = begin(waveCount(24, minIntervalMs = 3_000L))
        rt = SessionTimeline.advanceDueTransitions(rt, t0 + 8_000L).runtime
        // A habitual tap for the same breath is ignored…
        assertThat(SessionTimeline.recordTap(rt, t0 + 9_000L).feedback).isNull()
        // …a later one counts.
        assertThat(SessionTimeline.recordTap(rt, t0 + 11_000L).feedback).isEqualTo(TapFeedback.Bead)
    }

    // A tap a moment before the wave finished its breath, and then the wave, counted that breath twice.
    @Test
    fun aTapJustBeforeACycleEnds_isThatCyclesBead_notAnExtraOne() {
        var rt = begin(waveCount(24, minIntervalMs = 500L))
        val tap = SessionTimeline.recordTap(rt, t0 + 7_400L)
        assertThat(tap.feedback).isEqualTo(TapFeedback.Bead)
        rt = tap.runtime

        val cycle = SessionTimeline.advanceDueTransitions(rt, t0 + 8_000L)
        val cursor = cycle.runtime.cursor as RuntimeCursor.InStage
        assertThat(cursor.currentCount).isEqualTo(1)
        assertThat(cursor.waveCyclesCounted).isEqualTo(1)
        assertThat(cycle.runtime.totalBreathsCounted).isEqualTo(1)
        assertThat(cycle.feedback).isNull()
        assertThat(SessionTimeline.nextBoundary(cycle.runtime)?.atElapsed).isEqualTo(t0 + 16_000L)

        // The next breath is the wave's again.
        val next = SessionTimeline.advanceDueTransitions(cycle.runtime, t0 + 16_000L)
        assertThat((next.runtime.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(2)
        assertThat(next.feedback).isEqualTo(TapFeedback.Bead)
    }

    @Test
    fun aTapWhileTheCycleAlarmIsOverdue_isThatCyclesBead() {
        var rt = begin(waveCount(24, minIntervalMs = 500L))
        // The cycle ended at 8 s, but Doze held its alarm; the hand counts the breath first.
        rt = SessionTimeline.recordTap(rt, t0 + 8_600L).runtime
        val late = SessionTimeline.advanceDueTransitions(rt, t0 + 8_900L)
        assertThat((late.runtime.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(1)
        assertThat(late.feedback).isNull()
    }

    @Test
    fun aTapJustAfterAWaveBead_isIgnored_evenWithAShortRefractory() {
        var rt = begin(waveCount(24, minIntervalMs = 300L))
        rt = SessionTimeline.advanceDueTransitions(rt, t0 + 8_000L).runtime
        assertThat(SessionTimeline.recordTap(rt, t0 + 8_700L).feedback).isNull()
        assertThat(SessionTimeline.recordTap(rt, t0 + 10_000L).feedback).isEqualTo(TapFeedback.Bead)
    }

    @Test
    fun aCycleCreditedToATap_doesNotRingTheEndBellOfAStageItDidNotFinish() {
        var rt = begin(waveCount(3, minIntervalMs = 500L), waveCount(3))
        rt = SessionTimeline.advanceDueTransitions(rt, t0 + 8_000L).runtime
        rt = SessionTimeline.recordTap(rt, t0 + 15_500L).runtime
        // Count is 2 of 3; the 16 s cycle would have been the third, but the tap already took that breath.
        val cycle = SessionTimeline.advanceDueTransitions(rt, t0 + 16_000L)
        assertThat(cycle.bell).isNull()
        assertThat((cycle.runtime.cursor as RuntimeCursor.InStage).index).isEqualTo(0)
        assertThat((cycle.runtime.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(2)
    }

    @Test
    fun pause_disarmsTheWave_andResumeShiftsItByThePause() {
        var rt = begin(waveCount(24))
        rt = SessionTimeline.pause(rt, t0 + 5_000L)
        assertThat(SessionTimeline.nextBoundary(rt)).isNull()
        assertThat(SessionTimeline.advanceDueTransitions(rt, t0 + 60_000L).runtime).isEqualTo(rt)

        rt = SessionTimeline.resume(rt, t0 + 65_000L)
        assertThat(SessionTimeline.nextBoundary(rt)?.atElapsed).isEqualTo(t0 + 68_000L)
    }

    @Test
    fun overdueCycles_areAllCounted_afterDozeOrRestore() {
        val rt = begin(waveCount(24, milestone = 3))
        val result = SessionTimeline.advanceDueTransitions(rt, t0 + 3 * 8_000L + 500L)
        assertThat((result.runtime.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(3)
        assertThat(result.runtime.transitionSeq).isEqualTo(rt.transitionSeq + 3)
        assertThat(result.feedback).isEqualTo(TapFeedback.Milestone)
        assertThat(SessionTimeline.nextBoundary(result.runtime)?.atElapsed).isEqualTo(t0 + 32_000L)
    }

    @Test
    fun boundaries_followTheLengtheningCurve() {
        var rt = begin(waveCount(24))
        repeat(6) { k -> rt = SessionTimeline.advanceDueTransitions(rt, t0 + (k + 1) * 8_000L).runtime }
        // Cycle 6 is 2 % slower: 8 160 ms.
        assertThat(SessionTimeline.nextBoundary(rt)?.atElapsed).isEqualTo(t0 + 48_000L + 8_160L)
    }

    @Test
    fun waveWithoutAutoCount_leavesCountingToTheHands() {
        val rt = begin(waveCount(24, auto = false))
        assertThat(SessionTimeline.nextBoundary(rt)).isNull()
        assertThat(SessionTimeline.activeWave(rt)).isEqualTo(wave)
    }

    @Test
    fun timedStageWithWave_endsOnItsDuration() {
        val rt = begin(Stage(StageId.NEW, "", StageSpec.Timed(1.minutes, wave = wave), soft))
        assertThat(SessionTimeline.nextBoundary(rt)?.kind).isEqualTo(BoundaryKind.STAGE_END)
        assertThat(SessionTimeline.activeWave(rt)).isEqualTo(wave)
    }

    @Test
    fun activeWave_isNullOutsideAWaveStage() {
        val rt = begin(Stage(StageId.NEW, "", StageSpec.Timed(1.minutes), soft))
        assertThat(SessionTimeline.activeWave(rt)).isNull()
        assertThat(SessionTimeline.activeWave(SessionTimeline.end(rt, t0 + 1_000L).runtime)).isNull()
    }

    @Test
    fun skip_withAnOverdueBead_stillLeavesTheStage() {
        val rt = begin(waveCount(24), waveCount(24))
        val skipped = SessionTimeline.skip(rt, t0 + 8_200L)
        assertThat(skipped.runtime.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(skipped.runtime.skippedStages).containsExactly(0)
        // The breath that had already finished is still counted.
        assertThat(skipped.runtime.totalBreathsCounted).isEqualTo(1)
        assertThat(skipped.bell).isEqualTo(soft)
    }

    @Test
    fun aTapJustBeforeACycleEnds_coalescesAcrossAPause() {
        var rt = begin(waveCount(24, minIntervalMs = 500L))
        val tap = SessionTimeline.recordTap(rt, t0 + 7_200L)
        assertThat(tap.feedback).isEqualTo(TapFeedback.Bead)

        // Pause for 60 s between the early manual tap and the end of Cycle 0.
        rt = SessionTimeline.pause(tap.runtime, t0 + 7_400L)
        rt = SessionTimeline.resume(rt, t0 + 67_400L)

        val cycle = SessionTimeline.advanceDueTransitions(rt, t0 + 68_000L)
        val cursor = cycle.runtime.cursor as RuntimeCursor.InStage
        assertThat(cursor.currentCount).isEqualTo(1)
        assertThat(cursor.waveCyclesCounted).isEqualTo(1)
        assertThat(cycle.feedback).isNull()
    }

    @Test
    fun aTwoCycleOverdueAlarm_afterATapNearCycleOne_countsCycleZeroAndCoalescesCycleOne() {
        var rt = begin(waveCount(24, minIntervalMs = 500L))
        // Neither Cycle 0 (8 s) nor Cycle 1 (16 s) alarm has fired yet; user manually taps Cycle 1.
        rt = SessionTimeline.recordTap(rt, t0 + 15_200L).runtime

        val caughtUp = SessionTimeline.advanceDueTransitions(rt, t0 + 16_200L)
        val cursor = caughtUp.runtime.cursor as RuntimeCursor.InStage
        assertThat(cursor.waveCyclesCounted).isEqualTo(2)
        assertThat(cursor.currentCount).isEqualTo(2)
        assertThat(caughtUp.runtime.totalBreathsCounted).isEqualTo(2)
    }
}
