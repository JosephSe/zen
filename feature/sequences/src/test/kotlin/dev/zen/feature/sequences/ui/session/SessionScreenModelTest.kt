package dev.zen.feature.sequences.ui.session

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionPlan
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.session.SessionPhase
import dev.zen.feature.sequences.testing.SessionFixtures.count
import dev.zen.feature.sequences.testing.SessionFixtures.open
import dev.zen.feature.sequences.testing.SessionFixtures.plan
import dev.zen.feature.sequences.testing.SessionFixtures.timed
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SessionScreenModelTest {
    private val t0 = 1_000_000L

    private fun begin(plan: SessionPlan): SessionRuntime = SessionTimeline.start(plan, t0, 1_700_000_000_000L).runtime

    private fun model(rt: SessionRuntime, at: Long) = SessionScreenModel.from(rt, at)

    @Test
    fun preparing_countsDownPrepWithZeroSequenceProgress() {
        val rt = begin(plan(timed(1.minutes), prep = 10.seconds))
        val m = model(rt, t0 + 4_000)
        assertThat(m.phase).isEqualTo(SessionPhase.PREPARING)
        assertThat(m.stageIndex).isEqualTo(-1)
        assertThat(m.remainingMs).isEqualTo(6_000L)
        assertThat(m.stageProgress).isWithin(1e-4f).of(0.4f)
        assertThat(m.sequenceProgress).isEqualTo(0f)
        assertThat(m.acceptsCountTaps).isFalse()
    }

    @Test
    fun timed_reportsRemainingAndStageAndSequenceProgress() {
        val rt = begin(plan(timed(2.minutes, name = "Hong-Sau"), timed(2.minutes)))
        val m = model(rt, t0 + 60_000)
        assertThat(m.phase).isEqualTo(SessionPhase.TIMED)
        assertThat(m.stageIndex).isEqualTo(0)
        assertThat(m.stageCount).isEqualTo(2)
        assertThat(m.stageName).isEqualTo("Hong-Sau")
        assertThat(m.remainingMs).isEqualTo(60_000L)
        assertThat(m.stageProgress).isWithin(1e-4f).of(0.5f)
        assertThat(m.sequenceProgress ?: -1f).isWithin(1e-4f).of(0.25f)
    }

    @Test
    fun paused_freezesRemainingInPlace() {
        val rt = SessionTimeline.pause(begin(plan(timed(2.minutes))), t0 + 20_000)
        val atPause = model(rt, t0 + 20_000)
        val later = model(rt, t0 + 90_000)
        assertThat(later.isPaused).isTrue()
        assertThat(later.remainingMs).isEqualTo(atPause.remainingMs)
        assertThat(later.remainingMs).isEqualTo(100_000L)
        assertThat(later.stageProgress).isEqualTo(atPause.stageProgress)
    }

    @Test
    fun count_showsBeadsAndAcceptsTapsOnlyWhileRunning() {
        var rt = begin(plan(count(24), timed(1.minutes)))
        rt = SessionTimeline.recordTap(rt, t0 + 1_000).runtime
        rt = SessionTimeline.recordTap(rt, t0 + 2_000).runtime
        val m = model(rt, t0 + 3_000)
        assertThat(m.phase).isEqualTo(SessionPhase.COUNT)
        assertThat(m.currentCount).isEqualTo(2)
        assertThat(m.targetCount).isEqualTo(24)
        assertThat(m.stageProgress).isWithin(1e-4f).of(2f / 24f)
        assertThat(m.acceptsCountTaps).isTrue()
        // Count stages have no known duration: the first stage adds nothing to the outer ring.
        assertThat(m.sequenceProgress).isEqualTo(0f)

        val paused = model(SessionTimeline.pause(rt, t0 + 3_000), t0 + 3_000)
        assertThat(paused.acceptsCountTaps).isFalse()
    }

    @Test
    fun countOnlyPlan_hasNoSequenceRing() {
        val m = model(begin(plan(count(3))), t0)
        assertThat(m.sequenceProgress).isNull()
    }

    @Test
    fun openHorizon_countsDownToMinimumThenCountsUpPastIt() {
        val rt = begin(plan(open(15.minutes)))
        val before = model(rt, t0 + 5.minutes.inWholeMilliseconds)
        assertThat(before.phase).isEqualTo(SessionPhase.OPEN_BEFORE_HORIZON)
        assertThat(before.remainingMs).isEqualTo(10.minutes.inWholeMilliseconds)
        assertThat(before.minimumMs).isEqualTo(15.minutes.inWholeMilliseconds)

        val at = t0 + 19.minutes.inWholeMilliseconds + 18_000
        val past = model(SessionTimeline.advanceDueTransitions(rt, at).runtime, at)
        assertThat(past.phase).isEqualTo(SessionPhase.OPEN_PAST_HORIZON)
        assertThat(past.pastHorizonMs).isEqualTo(4.minutes.inWholeMilliseconds + 18_000)
        assertThat(past.remainingMs).isEqualTo(0L)
        assertThat(past.stageProgress).isEqualTo(1f)
        assertThat(past.sequenceProgress).isEqualTo(1f)
    }

    @Test
    fun finished_reportsOutcomeAndFullRings() {
        val rt = SessionTimeline.end(begin(plan(timed(1.minutes))), t0 + 10_000).runtime
        val m = model(rt, t0 + 10_000)
        assertThat(m.isFinished).isTrue()
        assertThat(m.outcome).isEqualTo(SessionOutcome.ENDED_EARLY)
        assertThat(m.stageIndex).isEqualTo(-1)
        assertThat(m.sequenceProgress).isEqualTo(1f)
    }

    @Test
    fun veilDelay_isTwoSecondsInCountAndDimAfterElsewhere() {
        assertThat(veilDelayMs(SessionPhase.COUNT, 10)).isEqualTo(2_000L)
        assertThat(veilDelayMs(SessionPhase.TIMED, 10)).isEqualTo(10_000L)
        assertThat(veilDelayMs(SessionPhase.OPEN_PAST_HORIZON, 30)).isEqualTo(30_000L)
        assertThat(veilDelayMs(SessionPhase.TIMED, 0)).isEqualTo(2_000L)
    }
}
