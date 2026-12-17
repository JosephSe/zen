package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.feature.sequences.session.SessionRuntimeCodec
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SessionTimelineTest {
    private val arrival = ArrivalPreludePlan(4000, 5000, WaveModality.HAPTIC)

    @Test fun arrivalSurvivesRestoreAndEndsBeforePrepWithoutCounting() {
        val saved = plan(count(12), prep = 10.seconds)
        val initial = SessionTimeline.start(saved, t0, wall0, arrival)
        assertThat(initial.bell).isNull()
        fun restore(rt: SessionRuntime) = requireNotNull(SessionRuntimeCodec.decode(SessionRuntimeCodec.encode(rt)))
        val rt = restore(initial.runtime)
        assertThat(rt.arriving).isTrue()
        val prep = SessionTimeline.advanceDueTransitions(rt, t0 + 60000)
        assertThat(prep.bell).isNull()
        val resumed = restore(prep.runtime)
        assertThat(resumed.arrivalConsumed).isTrue()
        assertThat(resumed.arriving).isFalse()
        assertThat(SessionTimeline.nextBoundary(resumed)).isEqualTo(ScheduledBoundary(t0 + 70000, start, BoundaryKind.PREP_END))
        val sit = SessionTimeline.advanceDueTransitions(resumed, t0 + 70000)
        assertThat(sit.bell).isEqualTo(start)
        assertThat(sit.runtime.plan).isEqualTo(saved)
        assertThat(sit.runtime.totalBreathsCounted).isEqualTo(0)
        assertThat(SessionTimeline.meditatedMs(sit.runtime, t0 + 70000)).isEqualTo(0L)
    }

    @Test fun stopPacingKeepsPrepAndLateRecoveryDoesNotRestartArrival() {
        val initial = SessionTimeline.start(plan(timed(1.minutes), prep = 10.seconds), t0, wall0, arrival).runtime
        val early = SessionTimeline.skip(initial, t0 + 5000).runtime
        assertThat(SessionTimeline.nextBoundary(early)?.atElapsed).isEqualTo(t0 + 15000)
        val late = SessionTimeline.advanceDueTransitions(initial, t0 + 75000).runtime
        assertThat(late.cursor).isEqualTo(RuntimeCursor.InStage(0))
        assertThat(SessionTimeline.meditatedMs(late, t0 + 75000)).isEqualTo(5000L)
    }

    @Test
    fun carrySnapshotsOnlyAtSelectedBoundaryAndDoesNotAddABell() {
        val sequence = plan(timed(1.minutes, Bell("bowl_g3")), open(Duration.ZERO))
        val started = begin(sequence.copy(bridgeChoice = ResonanceCatalog.LAST_OPEN))
        assertThat(started.runtime.resonance).isNull()
        val restored = requireNotNull(SessionRuntimeCodec.decode(SessionRuntimeCodec.encode(started.runtime)))
        val transition = SessionTimeline.advanceDueTransitions(restored, t0 + 60_000L)
        val ordinary = SessionTimeline.advanceDueTransitions(begin(sequence).runtime, t0 + 60_000L)
        assertThat(transition.bell).isEqualTo(ordinary.bell)
        assertThat(ordinary.runtime.resonance).isNull()
        val captured = requireNotNull(transition.runtime.resonance)
        assertThat(captured.sourceSoundId).isEqualTo("bowl_g3")
        assertThat(SessionRuntimeCodec.decode(SessionRuntimeCodec.encode(transition.runtime))?.resonance?.contentHash).isEqualTo(captured.contentHash)
    }

    private val soft = Bell("bowl_soft")
    private val bright = Bell("bowl_bright")
    private val chime = Bell("chime_wood")
    private val whisper = Bell("bowl_soft", strikes = 1)
    private val start = Bell("bell_tingsha")
    private val final = Bell("gong_temple", strikes = 3)

    private fun timed(duration: Duration, bell: Bell = soft) = Stage(StageId.NEW, "", StageSpec.Timed(duration), bell)

    private fun count(target: Int, milestone: Int = 12, minIntervalMs: Long = 3_000L, bell: Bell = soft) = Stage(StageId.NEW, "", StageSpec.Count(target, milestone, minIntervalMs), bell)

    private fun open(minimum: Duration, horizon: Bell? = whisper, bell: Bell = soft) = Stage(StageId.NEW, "", StageSpec.OpenHorizon(minimum, horizon), bell)

    private fun plan(vararg stages: Stage, prep: Duration = Duration.ZERO, startBell: Bell? = start) = SessionPlan(
        sequenceId = SequenceId(7L),
        sequenceName = "Test",
        stages = stages.toList(),
        prepDuration = prep,
        startBell = startBell,
        finalBell = final,
    )

    private val t0 = 1_000_000L
    private val wall0 = 1_700_000_000_000L

    private fun begin(plan: SessionPlan): Transition = SessionTimeline.start(plan, nowElapsed = t0, nowWall = wall0)

    // ---- start & preparing ------------------------------------------------------------------

    @Test
    fun start_withoutPrep_entersStageOneAndRingsStartBell() {
        val result = begin(plan(timed(1.minutes)))
        assertThat(result.runtime.cursor).isEqualTo(RuntimeCursor.InStage(0))
        assertThat(result.bell).isEqualTo(start)
        assertThat(result.runtime.startedWall).isEqualTo(wall0)
        assertThat(result.runtime.cursorStartedElapsed).isEqualTo(t0)
    }

    @Test
    fun preparing_withStartBell_schedulesBoundaryWithStartBell() {
        val rt = begin(plan(timed(1.minutes), prep = 10.seconds)).runtime
        assertThat(rt.cursor).isEqualTo(RuntimeCursor.Preparing)
        assertThat(SessionTimeline.nextBoundary(rt)).isEqualTo(ScheduledBoundary(t0 + 10_000, start, BoundaryKind.PREP_END))
    }

    @Test
    fun preparing_withoutStartBell_stillSchedulesSilentBoundary() {
        val result = begin(plan(timed(1.minutes), prep = 10.seconds, startBell = null))
        assertThat(result.bell).isNull()
        assertThat(SessionTimeline.nextBoundary(result.runtime)).isEqualTo(ScheduledBoundary(t0 + 10_000, null, BoundaryKind.PREP_END))

        val advanced = SessionTimeline.advanceDueTransitions(result.runtime, t0 + 10_000)
        assertThat(advanced.runtime.cursor).isEqualTo(RuntimeCursor.InStage(0))
        assertThat(advanced.bell).isNull()
        assertThat(advanced.runtime.cursorStartedElapsed).isEqualTo(t0 + 10_000)
        assertThat(advanced.runtime.transitionSeq).isEqualTo(result.runtime.transitionSeq + 1)
    }

    @Test
    fun prepTime_isNeverMeditated() {
        val rt = begin(plan(timed(1.minutes), prep = 30.seconds)).runtime
        assertThat(SessionTimeline.meditatedMs(rt, t0 + 20_000)).isEqualTo(0L)
        val inStage = SessionTimeline.advanceDueTransitions(rt, t0 + 45_000).runtime
        assertThat(SessionTimeline.meditatedMs(inStage, t0 + 45_000)).isEqualTo(15_000L)
    }

    @Test
    fun skipDuringPrep_startsStageOneWithZeroMeditated() {
        val rt = begin(plan(timed(1.minutes), prep = 30.seconds)).runtime
        val skipped = SessionTimeline.skip(rt, t0 + 12_000)
        assertThat(skipped.runtime.cursor).isEqualTo(RuntimeCursor.InStage(0))
        assertThat(skipped.runtime.accumulatedMeditatedMs).isEqualTo(0L)
        assertThat(skipped.runtime.skippedStages).isEmpty()
        assertThat(skipped.bell).isEqualTo(start)
        assertThat(SessionTimeline.meditatedMs(skipped.runtime, t0 + 12_000)).isEqualTo(0L)
        assertThat(SessionTimeline.nextBoundary(skipped.runtime)?.atElapsed).isEqualTo(t0 + 12_000 + 60_000)
    }

    // ---- timed & catch-up -------------------------------------------------------------------

    @Test
    fun timedBoundary_ringsStageBellAndAnchorsNextStageAtBoundary() {
        val rt = begin(plan(timed(1.minutes, bell = chime), timed(2.minutes))).runtime
        assertThat(SessionTimeline.nextBoundary(rt)).isEqualTo(ScheduledBoundary(t0 + 60_000, chime, BoundaryKind.STAGE_END))

        // Alarm delivered 400 ms late: the next stage still starts exactly at the boundary.
        val next = SessionTimeline.advanceDueTransitions(rt, t0 + 60_400)
        assertThat(next.bell).isEqualTo(chime)
        assertThat(next.runtime.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(next.runtime.cursorStartedElapsed).isEqualTo(t0 + 60_000)
        assertThat(next.runtime.completedStages).containsExactly(0)
        assertThat(SessionTimeline.meditatedMs(next.runtime, t0 + 60_400)).isEqualTo(60_400L)
    }

    @Test
    fun earlyAlarm_doesNothing() {
        val rt = begin(plan(timed(1.minutes))).runtime
        val result = SessionTimeline.advanceDueTransitions(rt, t0 + 59_999)
        assertThat(result.runtime).isEqualTo(rt)
        assertThat(result.bell).isNull()
    }

    @Test
    fun lastTimedStage_finishesCompletedWithFinalBell() {
        val rt = begin(plan(timed(1.minutes))).runtime
        val done = SessionTimeline.advanceDueTransitions(rt, t0 + 60_000)
        assertThat(done.runtime.cursor).isEqualTo(RuntimeCursor.Finished)
        assertThat(done.runtime.outcome).isEqualTo(SessionOutcome.COMPLETED)
        assertThat(done.bell).isEqualTo(final)
        assertThat(SessionTimeline.meditatedMs(done.runtime, t0 + 90_000)).isEqualTo(60_000L)
        assertThat(SessionTimeline.nextBoundary(done.runtime)).isNull()
    }

    @Test
    fun overdueCatchUp_acrossThreeTimedStages_playsOnlyLatestBell() {
        val rt = begin(plan(timed(1.minutes, bell = soft), timed(1.minutes, bell = bright), timed(1.minutes, bell = chime), timed(5.minutes), prep = 10.seconds)).runtime
        val caughtUp = SessionTimeline.advanceDueTransitions(rt, t0 + 10_000 + 3 * 60_000 + 5_000)
        assertThat(caughtUp.runtime.cursor).isEqualTo(RuntimeCursor.InStage(3))
        assertThat(caughtUp.bell).isEqualTo(chime)
        assertThat(caughtUp.runtime.accumulatedMeditatedMs).isEqualTo(180_000L)
        assertThat(caughtUp.runtime.completedStages).containsExactly(0, 1, 2)
        assertThat(caughtUp.runtime.transitionSeq).isEqualTo(rt.transitionSeq + 4)
        assertThat(caughtUp.runtime.cursorStartedElapsed).isEqualTo(t0 + 190_000)
    }

    @Test
    fun overdueCatchUp_stopsAtCountStage() {
        val rt = begin(plan(timed(1.minutes, bell = bright), count(5), timed(1.minutes))).runtime
        val result = SessionTimeline.advanceDueTransitions(rt, t0 + 10.minutes.inWholeMilliseconds)
        assertThat(result.runtime.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(result.bell).isEqualTo(bright)
        assertThat(SessionTimeline.nextBoundary(result.runtime)).isNull()
    }

    // ---- pause ------------------------------------------------------------------------------

    @Test
    fun multiplePauses_shiftBoundaryAndExcludePausedTime() {
        var rt = begin(plan(timed(1.minutes), timed(1.minutes))).runtime
        rt = SessionTimeline.pause(rt, t0 + 10_000)
        assertThat(SessionTimeline.nextBoundary(rt)).isNull()
        assertThat(SessionTimeline.advanceDueTransitions(rt, t0 + 999_999).runtime).isEqualTo(rt)
        assertThat(SessionTimeline.meditatedMs(rt, t0 + 50_000)).isEqualTo(10_000L)
        rt = SessionTimeline.resume(rt, t0 + 40_000)
        rt = SessionTimeline.pause(rt, t0 + 50_000)
        rt = SessionTimeline.resume(rt, t0 + 70_000)

        assertThat(rt.cursorPausedMs).isEqualTo(50_000L)
        assertThat(SessionTimeline.nextBoundary(rt)?.atElapsed).isEqualTo(t0 + 110_000)
        assertThat(SessionTimeline.meditatedMs(rt, t0 + 80_000)).isEqualTo(30_000L)

        val next = SessionTimeline.advanceDueTransitions(rt, t0 + 110_000).runtime
        assertThat(next.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(next.accumulatedMeditatedMs).isEqualTo(60_000L)
        assertThat(next.cursorPausedMs).isEqualTo(0L)
    }

    @Test
    fun pauseAndResume_areIdempotent() {
        val rt = begin(plan(timed(1.minutes))).runtime
        assertThat(SessionTimeline.resume(rt, t0 + 5)).isEqualTo(rt)
        val paused = SessionTimeline.pause(rt, t0 + 10)
        assertThat(SessionTimeline.pause(paused, t0 + 20)).isEqualTo(paused)
    }

    // ---- skip ------------------------------------------------------------------------------

    @Test
    fun skipMidStage_countsOnlyTimeActuallySat() {
        val rt = begin(plan(timed(10.minutes, bell = chime), timed(1.minutes))).runtime
        val skipped = SessionTimeline.skip(rt, t0 + 90_000)
        assertThat(skipped.runtime.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(skipped.runtime.skippedStages).containsExactly(0)
        assertThat(skipped.runtime.completedStages).isEmpty()
        assertThat(skipped.runtime.accumulatedMeditatedMs).isEqualTo(90_000L)
        assertThat(skipped.bell).isEqualTo(chime)
        assertThat(skipped.runtime.transitionSeq).isEqualTo(rt.transitionSeq + 1)
    }

    @Test
    fun skipLastStage_finishesWithFinalBell() {
        val rt = begin(plan(timed(10.minutes))).runtime
        val skipped = SessionTimeline.skip(rt, t0 + 5_000)
        assertThat(skipped.runtime.cursor).isEqualTo(RuntimeCursor.Finished)
        assertThat(skipped.runtime.outcome).isEqualTo(SessionOutcome.COMPLETED)
        assertThat(skipped.runtime.skippedStages).containsExactly(0)
        assertThat(skipped.bell).isEqualTo(final)
    }

    @Test
    fun skipWhilePaused_keepsNextStagePaused() {
        var rt = begin(plan(timed(10.minutes), timed(1.minutes))).runtime
        rt = SessionTimeline.pause(rt, t0 + 5_000)
        val skipped = SessionTimeline.skip(rt, t0 + 20_000).runtime
        assertThat(skipped.accumulatedMeditatedMs).isEqualTo(5_000L)
        assertThat(skipped.pausedAtElapsed).isEqualTo(t0 + 20_000)
        assertThat(SessionTimeline.meditatedMs(skipped, t0 + 60_000)).isEqualTo(5_000L)
        val resumed = SessionTimeline.resume(skipped, t0 + 30_000)
        assertThat(SessionTimeline.nextBoundary(resumed)?.atElapsed).isEqualTo(t0 + 90_000)
    }

    @Test
    fun skipOpenHorizonAfterHorizon_countsAsCompleted() {
        val rt = begin(plan(open(1.minutes), timed(1.minutes))).runtime
        val horizon = SessionTimeline.advanceDueTransitions(rt, t0 + 60_000).runtime
        val skipped = SessionTimeline.skip(horizon, t0 + 100_000).runtime
        assertThat(skipped.completedStages).containsExactly(0)
        assertThat(skipped.skippedStages).isEmpty()
        assertThat(skipped.accumulatedMeditatedMs).isEqualTo(100_000L)
    }

    // ---- count -----------------------------------------------------------------------------

    @Test
    fun countTaps_beadMilestoneAndRefractoryFiltering() {
        var rt = begin(plan(count(target = 24, milestone = 12, minIntervalMs = 3_000L), timed(1.minutes))).runtime
        var now = t0
        repeat(11) {
            now += 3_000
            val r = SessionTimeline.recordTap(rt, now)
            assertThat(r.feedback).isEqualTo(TapFeedback.Bead)
            rt = r.runtime
        }
        // Too soon: ignored entirely.
        val ignored = SessionTimeline.recordTap(rt, now + 2_999)
        assertThat(ignored.feedback).isNull()
        assertThat(ignored.runtime).isEqualTo(rt)

        now += 3_000
        val twelfth = SessionTimeline.recordTap(rt, now)
        assertThat(twelfth.feedback).isEqualTo(TapFeedback.Milestone)
        assertThat((twelfth.runtime.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(12)
        assertThat(twelfth.runtime.totalBreathsCounted).isEqualTo(12)
    }

    @Test
    fun firstTap_isNeverFilteredByRefractory() {
        val rt = begin(plan(count(target = 3))).runtime
        assertThat(SessionTimeline.recordTap(rt, t0 + 1).feedback).isEqualTo(TapFeedback.Bead)
    }

    @Test
    fun milestoneOff_alwaysBeads() {
        var rt = begin(plan(count(target = 5, milestone = 0, minIntervalMs = 500L), timed(1.minutes))).runtime
        repeat(4) { i ->
            val r = SessionTimeline.recordTap(rt, t0 + (i + 1) * 1_000L)
            assertThat(r.feedback).isEqualTo(TapFeedback.Bead)
            rt = r.runtime
        }
    }

    @Test
    fun countTargetReached_autoAdvancesWithTransitionBell() {
        var rt = begin(plan(count(target = 3, minIntervalMs = 500L, bell = chime), timed(1.minutes))).runtime
        rt = SessionTimeline.recordTap(rt, t0 + 4_000).runtime
        rt = SessionTimeline.recordTap(rt, t0 + 8_000).runtime
        val done = SessionTimeline.recordTap(rt, t0 + 12_000)
        assertThat(done.feedback).isEqualTo(TapFeedback.StageComplete)
        assertThat(done.bell).isEqualTo(chime)
        assertThat(done.runtime.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(done.runtime.completedStages).containsExactly(0)
        assertThat(done.runtime.accumulatedMeditatedMs).isEqualTo(12_000L)
        assertThat(done.runtime.totalBreathsCounted).isEqualTo(3)
        assertThat(done.runtime.cursorStartedElapsed).isEqualTo(t0 + 12_000)
        assertThat(done.runtime.transitionSeq).isEqualTo(rt.transitionSeq + 1)
    }

    @Test
    fun countAsLastStage_finishesWithFinalBell() {
        val rt = begin(plan(count(target = 1))).runtime
        val done = SessionTimeline.recordTap(rt, t0 + 2_000)
        assertThat(done.runtime.cursor).isEqualTo(RuntimeCursor.Finished)
        assertThat(done.runtime.outcome).isEqualTo(SessionOutcome.COMPLETED)
        assertThat(done.bell).isEqualTo(final)
    }

    @Test
    fun taps_areIgnoredWhilePausedOrOutsideCountStages() {
        val counting = begin(plan(count(target = 3))).runtime
        val paused = SessionTimeline.pause(counting, t0 + 100)
        assertThat(SessionTimeline.recordTap(paused, t0 + 5_000).feedback).isNull()

        val timedRt = begin(plan(timed(1.minutes))).runtime
        val r = SessionTimeline.recordTap(timedRt, t0 + 5_000)
        assertThat(r.feedback).isNull()
        assertThat(r.runtime).isEqualTo(timedRt)
    }

    @Test
    fun countStage_meditatedExcludesPauses() {
        var rt = begin(plan(count(target = 2, minIntervalMs = 500L), timed(1.minutes))).runtime
        rt = SessionTimeline.recordTap(rt, t0 + 10_000).runtime
        rt = SessionTimeline.pause(rt, t0 + 20_000)
        rt = SessionTimeline.resume(rt, t0 + 50_000)
        val done = SessionTimeline.recordTap(rt, t0 + 60_000).runtime
        assertThat(done.accumulatedMeditatedMs).isEqualTo(30_000L)
    }

    // ---- open horizon ----------------------------------------------------------------------

    @Test
    fun openHorizon_whispersOnceThenCountsUpWithoutBoundary() {
        val rt = begin(plan(open(15.minutes))).runtime
        assertThat(SessionTimeline.nextBoundary(rt)).isEqualTo(ScheduledBoundary(t0 + 900_000, whisper, BoundaryKind.HORIZON))

        val reached = SessionTimeline.advanceDueTransitions(rt, t0 + 900_100)
        assertThat(reached.bell).isEqualTo(whisper)
        assertThat(reached.runtime.cursor).isEqualTo(RuntimeCursor.InStage(0, horizonReached = true))
        assertThat(reached.runtime.transitionSeq).isEqualTo(rt.transitionSeq + 1)
        assertThat(SessionTimeline.nextBoundary(reached.runtime)).isNull()
        assertThat(SessionTimeline.advanceDueTransitions(reached.runtime, t0 + 5_000_000).runtime).isEqualTo(reached.runtime)
        assertThat(SessionTimeline.meditatedMs(reached.runtime, t0 + 1_158_000)).isEqualTo(1_158_000L)
    }

    @Test
    fun openHorizon_withoutWhisper_stillFlipsHorizonSilently() {
        val rt = begin(plan(open(1.minutes, horizon = null))).runtime
        assertThat(SessionTimeline.nextBoundary(rt)).isEqualTo(ScheduledBoundary(t0 + 60_000, null, BoundaryKind.HORIZON))
        val reached = SessionTimeline.advanceDueTransitions(rt, t0 + 60_000)
        assertThat(reached.bell).isNull()
        assertThat((reached.runtime.cursor as RuntimeCursor.InStage).horizonReached).isTrue()
    }

    @Test
    fun openHorizon_endBeforeMinimum_isEndedEarlyWithoutFinalBell() {
        val rt = begin(plan(timed(1.minutes), open(15.minutes))).runtime
        val inOpen = SessionTimeline.advanceDueTransitions(rt, t0 + 60_000).runtime
        val ended = SessionTimeline.end(inOpen, t0 + 60_000 + 300_000)
        assertThat(ended.outcome).isEqualTo(SessionOutcome.ENDED_EARLY)
        assertThat(ended.bell).isNull()
        assertThat(ended.runtime.cursor).isEqualTo(RuntimeCursor.Finished)
        assertThat(ended.runtime.accumulatedMeditatedMs).isEqualTo(360_000L)
        assertThat(ended.runtime.completedStages).containsExactly(0)
    }

    @Test
    fun openHorizon_endAfterMinimum_isCompletedWithFinalBell() {
        val rt = begin(plan(open(15.minutes))).runtime
        val reached = SessionTimeline.advanceDueTransitions(rt, t0 + 900_000).runtime
        val ended = SessionTimeline.end(reached, t0 + 1_158_000)
        assertThat(ended.outcome).isEqualTo(SessionOutcome.COMPLETED)
        assertThat(ended.bell).isEqualTo(final)
        assertThat(ended.runtime.completedStages).containsExactly(0)
        assertThat(ended.runtime.accumulatedMeditatedMs).isEqualTo(1_158_000L)
    }

    @Test
    fun openHorizon_endAfterMinimumWhileAsleep_catchesUpToCompleted() {
        val rt = begin(plan(open(15.minutes))).runtime
        val ended = SessionTimeline.end(rt, t0 + 1_000_000)
        assertThat(ended.outcome).isEqualTo(SessionOutcome.COMPLETED)
    }

    @Test
    fun openHorizon_zeroMinimum_isReachedImmediatelyAndCompletesOnEnd() {
        val rt = begin(plan(open(Duration.ZERO))).runtime
        assertThat((rt.cursor as RuntimeCursor.InStage).horizonReached).isTrue()
        assertThat(SessionTimeline.nextBoundary(rt)).isNull()
        val ended = SessionTimeline.end(rt, t0 + 1_000)
        assertThat(ended.outcome).isEqualTo(SessionOutcome.COMPLETED)
        assertThat(ended.bell).isEqualTo(final)
    }

    @Test
    fun endInTimedStage_isEndedEarlyAndKeepsTimeSat() {
        val rt = begin(plan(timed(10.minutes), timed(10.minutes), prep = 10.seconds)).runtime
        val inStage = SessionTimeline.advanceDueTransitions(rt, t0 + 10_000).runtime
        val ended = SessionTimeline.end(inStage, t0 + 70_000)
        assertThat(ended.outcome).isEqualTo(SessionOutcome.ENDED_EARLY)
        assertThat(ended.bell).isNull()
        assertThat(ended.runtime.accumulatedMeditatedMs).isEqualTo(60_000L)
        assertThat(ended.runtime.outcome).isEqualTo(SessionOutcome.ENDED_EARLY)
        assertThat(ended.runtime.transitionSeq).isEqualTo(inStage.transitionSeq + 1)
    }

    @Test
    fun endDuringPrep_meditatesNothing() {
        val rt = begin(plan(timed(10.minutes), prep = 30.seconds)).runtime
        val ended = SessionTimeline.end(rt, t0 + 20_000)
        assertThat(ended.outcome).isEqualTo(SessionOutcome.ENDED_EARLY)
        assertThat(ended.runtime.accumulatedMeditatedMs).isEqualTo(0L)
    }

    @Test
    fun finishedRuntime_ignoresEverything() {
        val done = SessionTimeline.advanceDueTransitions(begin(plan(timed(1.minutes))).runtime, t0 + 60_000).runtime
        assertThat(SessionTimeline.skip(done, t0 + 70_000).runtime).isEqualTo(done)
        assertThat(SessionTimeline.end(done, t0 + 70_000).runtime).isEqualTo(done)
        assertThat(SessionTimeline.pause(done, t0 + 70_000)).isEqualTo(done)
        assertThat(SessionTimeline.recordTap(done, t0 + 70_000).runtime).isEqualTo(done)
    }

    // ---- plan --------------------------------------------------------------------------------

    @Test
    fun plannedMs_sumsKnownDurationsWithoutPrep() {
        val p = plan(timed(2.minutes), count(24), open(15.minutes), prep = 30.seconds)
        assertThat(p.plannedMs).isEqualTo(17.minutes.inWholeMilliseconds)
    }

    @Test
    fun bellForStageEnd_lastStageUsesFinalBell() {
        val p = plan(timed(1.minutes, bell = chime), timed(1.minutes, bell = bright))
        assertThat(p.endBellFor(0)).isEqualTo(chime)
        assertThat(p.endBellFor(1)).isEqualTo(final)
    }
}
