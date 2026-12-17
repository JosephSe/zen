package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.sequences.session.SessionRuntimeCodec
import org.junit.Test
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class GroundKeyTest {
    @Test fun simultaneousWristTapCannotCountTheNextStage() {
        val initial = armed(sequence(StageSpec.Count(1, minIntervalMs = 0), StageSpec.Count(3, minIntervalMs = 0)), GroundMode.COUNT)
        val next = SessionTimeline.groundPair(initial, 4000).runtime
        assertThat(next.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(SessionTimeline.recordTap(restored(next), 4010).feedback).isNull()
        assertThat(SessionTimeline.recordTap(next, 5200).feedback).isEqualTo(TapFeedback.Bead)
    }

    private val profile = GroundProfile(0.015, 0.033, 10, 0.005)
    private fun sample(at: Long, hit: Boolean = false) = GroundSample(at, 0.0, 0.0, if (hit) 1.05 else 1.0)
    private fun detect(vararg hits: Long, mask: Long? = null): List<Long> {
        val detector = GroundKeyRecognizer(0.015, profile)
        return (0L..1500L step 10).mapNotNull { time ->
            if (time == mask) detector.mask(time + 300)
            detector.push(sample(time, time in hits))?.let { time }
        }
    }

    @Test fun pairEdgesAndDisambiguationTail() {
        assertThat(detect(200, 340)).containsExactly(470L)
        assertThat(detect(200, 500)).containsExactly(630L)
        assertThat(detect(200, 330)).isEmpty()
        assertThat(detect(200, 510)).isEmpty()
        assertThat(detect(200, 400, 520)).isEmpty()
        assertThat(detect(200, 400, mask = 450)).isEmpty()
        assertThat(detect(200)).isEmpty()
        assertThat(detect()).isEmpty()
    }

    @Test fun lowRateGapsTiltLiftAndContinuousMotionSuspend() {
        val fixtures = listOf(
            (0L..500L step 15).map { sample(it) },
            listOf(sample(0), sample(101)),
            listOf(sample(0), GroundSample(10, 0.16, 0.0, 0.987)),
            listOf(sample(0), GroundSample(10, 0.0, 0.0, 0.1)),
            (0L..500L step 10).map { sample(it, it % 20 == 10L) },
        )
        for (samples in fixtures) {
            val detector = GroundKeyRecognizer(0.015)
            samples.forEach { assertThat(detector.push(it)).isNull() }
            assertThat(detector.suspended).isTrue()
        }
    }

    @Test fun calibrationRequiresQuietFiveConsistentExamplesAndSeparation() {
        assertThat(GroundCalibration.threshold(List(500) { 0.001 })).isEqualTo(0.015)
        assertThat(GroundCalibration.threshold(List(399) { 0.001 })).isNull()
        val pair = KnockPair(Impact(100, 0.033, 10), Impact(300, 0.033, 10))
        val examples = List(5) { pair }
        assertThat(GroundCalibration.fit(0.015, examples, 0.005)).isEqualTo(profile)
        assertThat(GroundCalibration.fit(0.015, examples, 0.012)).isNull()
        assertThat(GroundCalibration.fit(0.015, examples.take(4), 0.005)).isNull()
        assertThat(GroundCalibration.fit(0.015, examples.take(4) + pair.copy(first = pair.first.copy(width = 50)), 0.005)).isNull()
    }

    private val bell = Bell("bowl_soft")
    private val repeat = StageSpec.Rounds(listOf(RoundStep("Step", 10.seconds)), 2, 3.seconds, bell)
    private fun sequence(vararg specs: StageSpec) = MeditationSequence(
        SequenceId(1), "Practice",
        specs.mapIndexed { index, spec ->
            Stage(StageId(7L + index), "", spec, bell)
        },
        Duration.ZERO, null, bell, 0, Instant.EPOCH, Instant.EPOCH,
    )
    private fun armed(seq: MeditationSequence, mode: GroundMode = GroundMode.BOUNDARY, resume: Boolean = true): SessionRuntime {
        val arm = GroundArm(mode, profile, resume, seq.stages.toString().groundHash(), "test")
        val ground = requireNotNull(GroundSession.create(seq, arm))
        val rt = SessionTimeline.start(seq.toSessionPlan(), 0, 0).runtime.copy(ground = ground)
        return rt.copy(ground = ground.checkpoint(rt, 0))
    }
    private fun restored(rt: SessionRuntime) = requireNotNull(SessionRuntimeCodec.decode(SessionRuntimeCodec.encode(rt)))

    @Test fun waitKeepsLogicalStepAcrossRecoveryAndRingsOnceOnResume() {
        val initial = armed(sequence(repeat))
        val pending = SessionTimeline.groundPair(initial, 3000).runtime
        assertThat(pending.ground?.pendingBoundaryHold).isEqualTo(BoundaryHold(7, 1, 1))
        val held = SessionTimeline.advanceDueTransitions(restored(pending), 14000)
        assertThat(held.bell).isNull()
        assertThat(held.runtime.isPaused).isTrue()
        assertThat(SessionTimeline.nextBoundary(held.runtime)).isNull()
        assertThat(SessionTimeline.meditatedMs(held.runtime, 22000)).isEqualTo(10000L)
        val resumed = SessionTimeline.groundPair(restored(held.runtime), 22000)
        assertThat(resumed.bell).isEqualTo(bell)
        assertThat(resumed.runtime.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(resumed.runtime.authority()).isEqualTo(InputAuthority.ORDINARY)
        assertThat(SessionTimeline.nextBoundary(resumed.runtime)?.atElapsed).isEqualTo(25000L)
        assertThat(SessionTimeline.resumeWithBoundary(restored(resumed.runtime), 22000).bell).isNull()
        assertThat(SessionTimeline.advanceDueTransitions(resumed.runtime, 25000).runtime.repeatIdentity()).isEqualTo(BoundaryHold(7, 2, 1))
    }

    @Test fun cancelBeforeBoundaryAndOrdinaryResume() {
        val pending = SessionTimeline.groundPair(armed(sequence(repeat)), 3000).runtime
        val canceled = SessionTimeline.groundPair(pending, 5000).runtime
        assertThat(canceled.ground?.pendingBoundaryHold).isNull()
        assertThat(SessionTimeline.advanceDueTransitions(canceled, 10000).bell).isEqualTo(bell)
        val held = SessionTimeline.advanceDueTransitions(pending, 10000).runtime
        assertThat(SessionTimeline.resumeWithBoundary(held, 17000).bell).isEqualTo(bell)
    }

    @Test fun oneAuthorityAcrossSourcesAndNoSensingInWaveOrOpen() {
        val manual = StageSpec.Count(2, minIntervalMs = 0)
        val auto = StageSpec.Count(5, wave = PranicWaveConfig(), autoCountFromWave = true)
        val initial = armed(sequence(manual, auto, StageSpec.OpenHorizon(Duration.ZERO)), GroundMode.COUNT)
        val counted = SessionTimeline.groundPair(initial, 3000).runtime
        assertThat(counted.totalBreathsCounted).isEqualTo(1)
        assertThat(SessionTimeline.recordTap(counted, 4199).feedback).isNull()
        val wave = SessionTimeline.recordTap(counted, 4200).runtime
        assertThat(wave.authority()).isEqualTo(InputAuthority.WAVE_AUTO)
        assertThat(SessionTimeline.recordTap(wave, 9000).feedback).isNull()
        assertThat(SessionTimeline.groundPair(wave, 9000).feedback).isNull()
        assertThat(wave.ground?.checkpoint(wave, 4200)?.listeningSince).isNull()
        val open = SessionTimeline.skip(wave, 9000).runtime
        assertThat(open.ground?.checkpoint(open, 9000)?.listeningSince).isNull()
        assertThat(sequence(StageSpec.Timed(2.minutes, PranicWaveConfig())).groundEstimate(GroundMode.BOUNDARY)).isEqualTo(0L)
    }

    @Test fun budgetSurvivesDeathAndPauseListeningIsCumulativeAndOptional() {
        val rt = restored(armed(sequence(repeat)))
        val g = requireNotNull(rt.ground)
        assertThat(g.checkpoint(rt, 3600000).listeningSince).isNull()
        val paused = SessionTimeline.pause(rt, 3000)
        val listening = g.checkpoint(paused, 3000)
        assertThat(listening.remaining(302999)).isEqualTo(1L)
        val expired = listening.checkpoint(paused, 303000)
        assertThat(expired.listeningSince).isNull()
        assertThat(expired.spent).isEqualTo(303000L)
        assertThat(expired.checkpoint(rt, 304000).listeningSince).isEqualTo(304000L)
        assertThat(expired.checkpoint(paused, 305000).listeningSince).isNull()
        val off = armed(sequence(repeat), resume = false)
        assertThat(off.ground?.checkpoint(SessionTimeline.pause(off, 5), 5)?.listeningSince).isNull()
    }
}
