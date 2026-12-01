package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SadhanaScalerTest {
    private val soft = Bell("bowl_soft")
    private val gong = Bell("gong_temple", strikes = 3)

    private fun timed(duration: Duration, wave: PranicWaveConfig? = null) = Stage(StageId(1), "T", StageSpec.Timed(duration, wave), soft)

    private fun count(target: Int, milestone: Int = 12, short: Int? = null, deep: Int? = null) = Stage(StageId(2), "C", StageSpec.Count(target, milestone, shortCount = short, deepCount = deep), soft)

    private fun open(minimum: Duration) = Stage(StageId(3), "O", StageSpec.OpenHorizon(minimum, soft), soft)

    private fun sequence(vararg stages: Stage, harmonic: Boolean = false) = MeditationSequence(
        id = SequenceId(7),
        name = "Kriya",
        stages = stages.toList(),
        prepDuration = 10.seconds,
        startBell = Bell("bowl_soft", strikes = 2, vibrate = true),
        finalBell = gong,
        sortOrder = 0,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        harmonicProgression = harmonic,
    )

    private fun MeditationSequence.durationOf(index: Int): Duration = when (val spec = stages[index].spec) {
        is StageSpec.Timed -> spec.duration
        is StageSpec.OpenHorizon -> spec.minimumDuration
        is StageSpec.Count -> error("count stage")
        is StageSpec.Rounds -> spec.totalDuration
    }

    private fun MeditationSequence.countOf(index: Int): StageSpec.Count = stages[index].spec as StageSpec.Count

    @Test
    fun daily_returnsTheStoredSequenceUnchanged() {
        val stored = sequence(timed(10.minutes), count(24), open(15.minutes))
        assertThat(SadhanaScaler.scale(stored, SadhanaDepth.DAILY)).isEqualTo(stored)
    }

    @Test
    fun short_scalesTimedStagesOfThreeMinutesOrMore_toTheNearestHalfMinute() {
        val scaled = SadhanaScaler.scale(sequence(timed(10.minutes), timed(5.minutes), timed(3.minutes), timed(179.seconds)), SadhanaDepth.SHORT)

        assertThat(scaled.durationOf(0)).isEqualTo(6.5.minutes) // 6:30
        assertThat(scaled.durationOf(1)).isEqualTo(3.5.minutes) // 3:15 rounds half up to 3:30
        assertThat(scaled.durationOf(2)).isEqualTo(2.minutes) // 1:57
        assertThat(scaled.durationOf(3)).isEqualTo(179.seconds) // short ritual stages stay as saved
    }

    @Test
    fun short_scalesOpenHorizonMinimum_neverBelowOneMinuteUnlessSavedShorter() {
        val scaled = SadhanaScaler.scale(sequence(open(15.minutes), open(1.minutes), open(40.seconds), open(Duration.ZERO)), SadhanaDepth.SHORT)

        assertThat(scaled.durationOf(0)).isEqualTo(10.minutes) // 9:45 rounds half up to 10:00
        assertThat(scaled.durationOf(1)).isEqualTo(1.minutes) // 0:39 → 0:30, floored at 1 min
        assertThat(scaled.durationOf(2)).isEqualTo(40.seconds) // the floor never lengthens a stage
        assertThat(scaled.durationOf(3)).isEqualTo(Duration.ZERO)
    }

    @Test
    fun short_mapsCountStagesOfTwelveOrMore_toShortCountOrHalfWithFloorOfTwelve() {
        val scaled = SadhanaScaler.scale(sequence(count(24), count(36), count(14), count(12), count(11), count(24, short = 14)), SadhanaDepth.SHORT)

        assertThat(scaled.stages.map { (it.spec as StageSpec.Count).targetCount }).containsExactly(12, 18, 12, 12, 11, 14).inOrder()
    }

    @Test
    fun deep_scalesTimedAndOpenHorizonByOneAndAHalf_cappedAtFourHours() {
        val scaled = SadhanaScaler.scale(sequence(timed(10.minutes), timed(200.seconds), timed(2.minutes), timed(3.hours), open(15.minutes), open(3.hours)), SadhanaDepth.DEEP)

        assertThat(scaled.durationOf(0)).isEqualTo(15.minutes)
        assertThat(scaled.durationOf(1)).isEqualTo(5.minutes)
        assertThat(scaled.durationOf(2)).isEqualTo(2.minutes)
        assertThat(scaled.durationOf(3)).isEqualTo(4.hours)
        assertThat(scaled.durationOf(4)).isEqualTo(22.5.minutes)
        assertThat(scaled.durationOf(5)).isEqualTo(4.hours)
    }

    @Test
    fun deep_mapsCountStagesOfTwelveOrMore_toDeepCountOrDouble_cappedAtMax() {
        val scaled = SadhanaScaler.scale(sequence(count(24), count(36), count(12), count(3), count(24, deep = 30), count(150)), SadhanaDepth.DEEP)

        assertThat(scaled.stages.map { (it.spec as StageSpec.Count).targetCount })
            .containsExactly(48, 72, 24, 3, 30, SequenceRules.COUNT_MAX)
            .inOrder()
    }

    @Test
    fun scaledCount_keepsMilestonesWithinTheNewTarget() {
        val short = SadhanaScaler.scale(sequence(count(24, milestone = 24), count(24, milestone = 6)), SadhanaDepth.SHORT)

        assertThat(short.countOf(0).milestoneEvery).isEqualTo(12)
        assertThat(short.countOf(1).milestoneEvery).isEqualTo(6)
    }

    @Test
    fun storedOverridesOutsideTheirRange_areClamped() {
        assertThat(SadhanaScaler.scale(sequence(count(24, short = 30)), SadhanaDepth.SHORT).countOf(0).targetCount).isEqualTo(24)
        assertThat(SadhanaScaler.scale(sequence(count(24, deep = 20)), SadhanaDepth.DEEP).countOf(0).targetCount).isEqualTo(24)
    }

    @Test
    fun defaults_matchThePlanExamples() {
        assertThat(SadhanaScaler.defaultShortCount(24)).isEqualTo(12)
        assertThat(SadhanaScaler.defaultShortCount(14)).isEqualTo(12)
        assertThat(SadhanaScaler.defaultDeepCount(24)).isEqualTo(48)
        assertThat(SadhanaScaler.defaultDeepCount(36)).isEqualTo(72)
        assertThat(SadhanaScaler.defaultDeepCount(200)).isEqualTo(SequenceRules.COUNT_MAX)
        assertThat(SadhanaScaler.isScalableCount(12)).isTrue()
        assertThat(SadhanaScaler.isScalableCount(11)).isFalse()
    }

    @Test
    fun scaling_keepsEverythingElse() {
        val wave = PranicWaveConfig()
        val stored = sequence(timed(10.minutes, wave = wave), count(24, short = 14, deep = 30))
        val scaled = SadhanaScaler.scale(stored, SadhanaDepth.DEEP)

        assertThat(scaled.copy(stages = stored.stages)).isEqualTo(stored)
        assertThat(scaled.stages.map { it.id }).isEqualTo(stored.stages.map { it.id })
        assertThat((scaled.stages[0].spec as StageSpec.Timed).wave).isEqualTo(wave)
        assertThat(scaled.countOf(1).shortCount).isEqualTo(14)
        assertThat(scaled.countOf(1).deepCount).isEqualTo(30)
    }

    @Test
    fun harmonicProgression_stepsStageOpeningsUpTheLadder_andHoldsAtTheTop() {
        val plan = sequence(timed(1.minutes), timed(1.minutes), timed(1.minutes), timed(1.minutes), timed(1.minutes), open(1.minutes), harmonic = true).toSessionPlan()

        // The start bell opens stage 1; each stage's end bell opens the next one.
        assertThat(plan.startBell).isEqualTo(Bell("bowl_c3", strikes = 2, vibrate = true))
        assertThat(plan.stages.dropLast(1).map { it.endBell.soundId })
            .containsExactly("bowl_eb3", "bowl_g3", "bowl_bb3", "bowl_bb3", "bowl_bb3")
            .inOrder()
        // The closing bell, the last stage's own bell and the horizon whisper keep the user's choice.
        assertThat(plan.finalBell).isEqualTo(gong)
        assertThat(plan.stages.last().endBell).isEqualTo(soft)
        assertThat((plan.stages.last().spec as StageSpec.OpenHorizon).horizonBell).isEqualTo(soft)
    }

    @Test
    fun harmonicProgression_keepsStrikesAndHapticsOfEachBell_andASilentStart() {
        val loud = Bell("chime_wood", strikes = 3, vibrate = true, earsSealed = true)
        val stored = sequence(timed(1.minutes).copy(endBell = loud), timed(1.minutes), harmonic = true).copy(startBell = null)
        val plan = stored.toSessionPlan()

        assertThat(plan.startBell).isNull()
        assertThat(plan.stages[0].endBell).isEqualTo(loud.copy(soundId = "bowl_eb3"))
    }

    @Test
    fun harmonicProgressionOff_keepsEveryBell() {
        val stored = sequence(timed(1.minutes), timed(1.minutes))
        val plan = stored.toSessionPlan()

        assertThat(plan.startBell).isEqualTo(stored.startBell)
        assertThat(plan.stages).isEqualTo(stored.stages)
    }

    @Test
    fun toSessionPlan_snapshotsTheDepth_withoutTouchingTheStoredSequence() {
        val stored = sequence(timed(10.minutes), count(24), open(15.minutes), harmonic = true)
        val snapshot = stored.copy()

        val short = stored.toSessionPlan(SadhanaDepth.SHORT)
        val deep = stored.toSessionPlan(SadhanaDepth.DEEP)

        assertThat(stored).isEqualTo(snapshot)
        assertThat(short.depth).isEqualTo(SadhanaDepth.SHORT)
        assertThat(deep.depth).isEqualTo(SadhanaDepth.DEEP)
        assertThat(stored.toSessionPlan().depth).isEqualTo(SadhanaDepth.DAILY)
        assertThat(short.plannedMs).isEqualTo((6.5.minutes + 10.minutes).inWholeMilliseconds)
        assertThat(deep.plannedMs).isEqualTo((15.minutes + 22.5.minutes).inWholeMilliseconds)
        assertThat((deep.stages[1].spec as StageSpec.Count).targetCount).isEqualTo(48)
        assertThat(deep.stages[0].endBell.soundId).isEqualTo("bowl_eb3")
    }

    @Test
    fun changes_listOnlyTheStagesADepthAlters_inOrder() {
        val stored = sequence(timed(2.minutes), count(3), timed(10.minutes), count(24), open(15.minutes))

        assertThat(SadhanaScaler.changes(stored, SadhanaDepth.DAILY)).isEmpty()
        assertThat(SadhanaScaler.changes(stored, SadhanaDepth.SHORT))
            .containsExactly(
                DepthChange.Length(index = 2, stageName = "T", from = 10.minutes, to = 6.5.minutes),
                DepthChange.Beads(index = 3, stageName = "C", from = 24, to = 12),
                DepthChange.Length(index = 4, stageName = "O", from = 15.minutes, to = 10.minutes),
            ).inOrder()
        assertThat(SadhanaScaler.changes(sequence(timed(2.minutes), count(3)), SadhanaDepth.DEEP)).isEmpty()
    }
}
