package dev.zen.feature.sequences.session

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionPlan
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.WaveModality
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SessionNotificationModelAndCodecTest {
    private val t0 = 500_000L
    private val wall = 1_700_000_000_000L

    private val plan =
        SessionPlan(
            sequenceId = SequenceId(3L),
            sequenceName = "Kriya",
            stages =
            listOf(
                Stage(StageId(1L), "Hong-Sau", StageSpec.Timed(5.minutes), Bell("bowl_soft")),
                Stage(StageId(2L), "", StageSpec.Count(24, 12, 4_000L), Bell("chime_wood", vibrate = true)),
                Stage(StageId(3L), "Paravastha", StageSpec.OpenHorizon(15.minutes, Bell("bowl_soft")), Bell("bowl_soft", earsSealed = true)),
            ),
            prepDuration = 10.seconds,
            startBell = null,
            finalBell = Bell("gong_temple", strikes = 3),
        )

    private fun model(rt: dev.zen.feature.sequences.domain.SessionRuntime, now: Long) = SessionNotificationModel.from(rt, now, wall + (now - t0))

    @Test
    fun preparingAndTimed_countDownToTheBoundary() {
        val rt = SessionTimeline.start(plan, t0, wall).runtime
        val prep = model(rt, t0 + 4_000)
        assertThat(prep.phase).isEqualTo(SessionPhase.PREPARING)
        assertThat(prep.chronometer).isEqualTo(Chronometer(wall + 10_000, countDown = true))

        val timed = SessionTimeline.advanceDueTransitions(rt, t0 + 10_000).runtime
        val m = model(timed, t0 + 70_000)
        assertThat(m.phase).isEqualTo(SessionPhase.TIMED)
        assertThat(m.chronometer).isEqualTo(Chronometer(wall + 310_000, countDown = true))
        assertThat(m.stageName).isEqualTo("Hong-Sau")
    }

    @Test
    fun paused_hasNoChronometerButKnowsTimeLeft() {
        var rt = SessionTimeline.advanceDueTransitions(SessionTimeline.start(plan, t0, wall).runtime, t0 + 10_000).runtime
        rt = SessionTimeline.pause(rt, t0 + 70_000)
        val m = model(rt, t0 + 200_000)
        assertThat(m.chronometer).isNull()
        assertThat(m.isPaused).isTrue()
        assertThat(m.pausedRemainingMs).isEqualTo(240_000L)
    }

    @Test
    fun countStage_isStaticText() {
        var rt = SessionTimeline.advanceDueTransitions(SessionTimeline.start(plan, t0, wall).runtime, t0 + 310_000).runtime
        rt = SessionTimeline.recordTap(rt, t0 + 320_000).runtime
        val m = model(rt, t0 + 321_000)
        assertThat(m.phase).isEqualTo(SessionPhase.COUNT)
        assertThat(m.chronometer).isNull()
        assertThat(m.currentCount).isEqualTo(1)
        assertThat(m.targetCount).isEqualTo(24)
    }

    @Test
    fun openHorizon_countsDownThenUpFromStageStart() {
        var rt = SessionTimeline.advanceDueTransitions(SessionTimeline.start(plan, t0, wall).runtime, t0 + 310_000).runtime
        rt = SessionTimeline.skip(rt, t0 + 400_000).runtime
        val before = model(rt, t0 + 400_000)
        assertThat(before.phase).isEqualTo(SessionPhase.OPEN_BEFORE_HORIZON)
        assertThat(before.chronometer).isEqualTo(Chronometer(wall + 400_000 + 900_000, countDown = true))

        rt = SessionTimeline.advanceDueTransitions(rt, t0 + 1_300_000).runtime
        val after = model(rt, t0 + 1_500_000)
        assertThat(after.phase).isEqualTo(SessionPhase.OPEN_PAST_HORIZON)
        assertThat(after.chronometer).isEqualTo(Chronometer(wall + 400_000, countDown = false))
    }

    @Test
    fun codec_roundTripsEveryCursorAndField() {
        var rt = SessionTimeline.start(plan, t0, wall).runtime
        assertThat(SessionRuntimeCodec.decode(SessionRuntimeCodec.encode(rt))).isEqualTo(rt)

        rt = SessionTimeline.advanceDueTransitions(rt, t0 + 310_000).runtime
        rt = SessionTimeline.recordTap(rt, t0 + 320_000).runtime
        rt = SessionTimeline.pause(rt, t0 + 321_000)
        assertThat(SessionRuntimeCodec.decode(SessionRuntimeCodec.encode(rt))).isEqualTo(rt)

        rt = SessionTimeline.resume(rt, t0 + 330_000)
        rt = SessionTimeline.skip(rt, t0 + 340_000).runtime
        rt = SessionTimeline.end(rt, t0 + 400_000).runtime
        assertThat(SessionRuntimeCodec.decode(SessionRuntimeCodec.encode(rt))).isEqualTo(rt)
    }

    @Test
    fun codec_roundTripsPranicWaveAndAutoCountProgress() {
        val wave = PranicWaveConfig(inhaleMs = 4_000L, crownHoldMs = 0L, exhaleMs = 4_000L, rootHoldMs = 0L, lengtheningPctPerSixCycles = 3f, modality = WaveModality.BOTH)
        val wavePlan =
            plan.copy(
                stages =
                listOf(
                    Stage(StageId(1L), "Pranayama", StageSpec.Timed(1.minutes, wave = wave), Bell("bowl_soft")),
                    Stage(StageId(2L), "Kriya", StageSpec.Count(24, 12, 4_000L, wave = wave, autoCountFromWave = true), Bell("chime_wood")),
                ),
            )
        var rt = SessionTimeline.start(wavePlan, t0, wall).runtime
        rt = SessionTimeline.advanceDueTransitions(rt, t0 + 10_000 + 60_000 + 16_000).runtime
        rt = SessionTimeline.recordTap(rt, t0 + 10_000 + 60_000 + 23_200).runtime
        val cursor = rt.cursor as RuntimeCursor.InStage
        assertThat(cursor.index).isEqualTo(1)
        assertThat(cursor.waveCyclesCounted).isEqualTo(2)
        assertThat(cursor.lastManualTapActiveMs).isEqualTo(23_200L)

        val decoded = SessionRuntimeCodec.decode(SessionRuntimeCodec.encode(rt))
        assertThat(decoded).isEqualTo(rt)
        assertThat(decoded?.let { SessionTimeline.nextBoundary(it) }).isEqualTo(SessionTimeline.nextBoundary(rt))
    }

    @Test
    fun codec_decodesSnapshotsWrittenBeforeThePranicWaveAndTheDepthDial() {
        val rt = SessionTimeline.advanceDueTransitions(SessionTimeline.start(plan, t0, wall).runtime, t0 + 310_000).runtime
        val legacy =
            SessionRuntimeCodec
                .encode(rt)
                .replace(""","wave":null""", "")
                .replace(""","autoCountFromWave":false""", "")
                .replace(""","waveCyclesCounted":0""", "")
                .replace(""","lastManualTapActiveMs":null""", "")
                .replace(""","shortCount":null""", "")
                .replace(""","deepCount":null""", "")
                .replace(""","depth":"DAILY"""", "")
        assertThat(legacy).doesNotContain("wave")
        assertThat(legacy).doesNotContain("lastManualTapActiveMs")
        assertThat(legacy).doesNotContain("Count\":null")
        assertThat(legacy).doesNotContain("depth")
        assertThat(SessionRuntimeCodec.decode(legacy)).isEqualTo(rt)
    }

    @Test
    fun codec_roundTripsTheDepthAndCountOverrides() {
        val deepPlan =
            plan.copy(
                stages = listOf(Stage(StageId(2L), "Kriya", StageSpec.Count(48, 12, 4_000L, shortCount = 14, deepCount = 48), Bell("bowl_eb3"))),
                startBell = Bell("bowl_c3", strikes = 2),
                depth = SadhanaDepth.DEEP,
            )
        val rt = SessionTimeline.start(deepPlan, t0, wall).runtime

        val decoded = SessionRuntimeCodec.decode(SessionRuntimeCodec.encode(rt))
        assertThat(decoded).isEqualTo(rt)
        assertThat(decoded?.plan?.depth).isEqualTo(SadhanaDepth.DEEP)
        // An unknown depth from a future build degrades to Daily instead of dropping the sit.
        val future = SessionRuntimeCodec.encode(rt).replace(""""depth":"DEEP"""", """"depth":"ULTRA"""")
        assertThat(SessionRuntimeCodec.decode(future)?.plan?.depth).isEqualTo(SadhanaDepth.DAILY)
    }

    @Test
    fun codec_rejectsGarbage() {
        assertThat(SessionRuntimeCodec.decode("{not json")).isNull()
        assertThat(SessionRuntimeCodec.decode("""{"version":99}""")).isNull()
    }
}
