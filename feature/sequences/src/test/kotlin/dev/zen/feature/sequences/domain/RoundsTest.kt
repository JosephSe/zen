package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class RoundsTest {
    private val soft = Bell("bowl_soft")
    private val chime = Bell("chime_wood", vibrate = true)
    private val gong = Bell("gong_temple", strikes = 3)
    private val blockEnd = Bell("bowl_bright", strikes = 2)

    /** Vishuddhi 10 s, Nabhi 30 s, 5 s break, 3 rounds. */
    private val vishuddhiNabhi =
        StageSpec.Rounds(
            steps = listOf(RoundStep("Vishuddhi", 10.seconds), RoundStep("Nabhi", 30.seconds)),
            rounds = 3,
            restBetween = 5.seconds,
            stepBell = chime,
        )

    private fun stage(id: Long, name: String, spec: StageSpec, bell: Bell = soft) = Stage(StageId(id), name, spec, bell)

    private fun sequence(vararg stages: Stage, harmonic: Boolean = false) = MeditationSequence(
        id = SequenceId(7),
        name = "Kriya",
        stages = stages.toList(),
        prepDuration = 10.seconds,
        startBell = soft,
        finalBell = gong,
        sortOrder = 0,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        harmonicProgression = harmonic,
    )

    private fun List<Stage>.timedSeconds(): List<Long> = map { (it.spec as StageSpec.Timed).duration.inWholeSeconds }

    @Test
    fun totalDuration_countsEveryRoundAndOnlyTheBreaksBetweenThem() {
        assertThat(vishuddhiNabhi.roundDuration).isEqualTo(40.seconds)
        assertThat(vishuddhiNabhi.totalDuration).isEqualTo(130.seconds) // 3 × 40 s + 2 × 5 s
        assertThat(vishuddhiNabhi.copy(rounds = 1).totalDuration).isEqualTo(40.seconds)
        assertThat(vishuddhiNabhi.copy(restBetween = Duration.ZERO).totalDuration).isEqualTo(120.seconds)
    }

    @Test
    fun expand_playsEachRoundInOrder_withBreaksOnlyBetweenRounds() {
        val expanded = RoundsExpander.expand(stage(2, "Vishuddhi–Nabhi", vishuddhiNabhi, blockEnd))

        assertThat(expanded.map { it.name })
            .containsExactly(
                "Vishuddhi 1/3",
                "Nabhi 1/3",
                "Break",
                "Vishuddhi 2/3",
                "Nabhi 2/3",
                "Break",
                "Vishuddhi 3/3",
                "Nabhi 3/3",
            ).inOrder()
        assertThat(expanded.timedSeconds()).containsExactly(10L, 30L, 5L, 10L, 30L, 5L, 10L, 30L).inOrder()
        assertThat(expanded.all { it.id == StageId(2) }).isTrue()
    }

    @Test
    fun expand_ringsTheStepBellInside_andTheStageBellAfterTheLastRound() {
        val expanded = RoundsExpander.expand(stage(2, "VN", vishuddhiNabhi, blockEnd))

        assertThat(expanded.dropLast(1).map { it.endBell }.distinct()).containsExactly(chime)
        assertThat(expanded.last().endBell).isEqualTo(blockEnd)
    }

    @Test
    fun expand_namesBlankStepsByPosition_andDropsTheRoundSuffixForOneRound() {
        val spec = StageSpec.Rounds(listOf(RoundStep("", 20.seconds), RoundStep("  ", 15.seconds)), rounds = 1)

        assertThat(RoundsExpander.expand(stage(1, "", spec)).map { it.name }).containsExactly("Step 1", "Step 2").inOrder()
    }

    @Test
    fun expand_leavesOtherStagesUntouched() {
        val timed = stage(1, "Sit", StageSpec.Timed(5.minutes))
        assertThat(RoundsExpander.expand(timed)).containsExactly(timed)
    }

    @Test
    fun sessionPlan_expandsRoundsInPlace_keepingTheSequenceOrderAndFinalBell() {
        val plan =
            sequence(
                stage(1, "Talabya", StageSpec.Timed(2.minutes)),
                stage(2, "VN", vishuddhiNabhi, blockEnd),
                stage(3, "Mala", StageSpec.Count(24)),
            ).toSessionPlan()

        assertThat(plan.stages).hasSize(10)
        assertThat(plan.stages.first().name).isEqualTo("Talabya")
        assertThat(plan.stages[1].name).isEqualTo("Vishuddhi 1/3")
        assertThat(plan.stages[8].name).isEqualTo("Nabhi 3/3")
        assertThat(plan.stages[8].endBell).isEqualTo(blockEnd)
        assertThat(plan.stages.last().spec).isInstanceOf(StageSpec.Count::class.java)
        assertThat(plan.stages.none { it.spec is StageSpec.Rounds }).isTrue()
        assertThat(plan.plannedMs).isEqualTo((2.minutes + 130.seconds).inWholeMilliseconds)
    }

    @Test
    fun sessionPlan_endingInRounds_closesWithTheFinalBell() {
        val plan = sequence(stage(1, "VN", vishuddhiNabhi, blockEnd)).toSessionPlan()

        assertThat(plan.endBellFor(plan.stages.lastIndex)).isEqualTo(gong)
        assertThat(plan.endBellFor(0)).isEqualTo(chime)
    }

    @Test
    fun sessionPlan_playsRoundsAsSavedAtEveryDepth() {
        val stored = sequence(stage(1, "VN", vishuddhiNabhi), stage(2, "Sit", StageSpec.Timed(10.minutes)))

        SadhanaDepth.entries.forEach { depth ->
            val stages = stored.toSessionPlan(depth).stages
            assertThat(stages.take(8).timedSeconds()).containsExactly(10L, 30L, 5L, 10L, 30L, 5L, 10L, 30L).inOrder()
        }
        assertThat(SadhanaScaler.changes(stored, SadhanaDepth.SHORT).map { it.index }).containsExactly(1)
    }

    @Test
    fun sessionPlan_harmonicLadder_stepsPerSavedStage_notPerRound() {
        val plan =
            sequence(
                stage(1, "Talabya", StageSpec.Timed(2.minutes)),
                stage(2, "VN", vishuddhiNabhi, blockEnd),
                stage(3, "Sit", StageSpec.Timed(5.minutes)),
                harmonic = true,
            ).toSessionPlan()

        // Talabya's end bell opens the block one bowl up; the block's own end opens "Sit" one higher.
        assertThat(plan.stages[0].endBell.soundId).isEqualTo(HarmonicProgression.bowlFor(1))
        assertThat(plan.stages[1].endBell).isEqualTo(chime)
        assertThat(plan.stages[8].endBell.soundId).isEqualTo(HarmonicProgression.bowlFor(2))
    }

    @Test
    fun timeline_runsTheExpandedBlockWithABellAtEveryChange() {
        val plan = sequence(stage(1, "VN", vishuddhiNabhi, blockEnd)).copy(prepDuration = Duration.ZERO).toSessionPlan()
        var rt = SessionTimeline.start(plan, nowElapsed = 0L, nowWall = 0L).runtime
        val bells = mutableListOf<Bell?>()
        var now = 0L
        while (!rt.isFinished) {
            val boundary = SessionTimeline.nextBoundary(rt) ?: break
            now = boundary.atElapsed
            val transition = SessionTimeline.advanceDueTransitions(rt, now)
            bells += transition.bell
            rt = transition.runtime
        }

        assertThat(now.milliseconds).isEqualTo(130.seconds)
        assertThat(rt.outcome).isEqualTo(SessionOutcome.COMPLETED)
        assertThat(bells).containsExactly(chime, chime, chime, chime, chime, chime, chime, gong).inOrder()
    }

    @Test
    fun sanitized_clampsRoundsStepsAndBreak() {
        val wild =
            StageSpec.Rounds(
                steps = List(12) { RoundStep(" Step ", 2.hours) } + RoundStep("Tiny", 200.milliseconds),
                rounds = 500,
                restBetween = 1.hours,
                stepBell = Bell("", strikes = 9),
            ).sanitized() as StageSpec.Rounds

        assertThat(wild.steps).hasSize(RoundsRules.STEPS_MAX)
        assertThat(wild.steps.first().name).isEqualTo("Step")
        assertThat(wild.steps.first().duration).isEqualTo(RoundsRules.STEP_MAX)
        assertThat(wild.rounds).isEqualTo(RoundsRules.ROUNDS_MAX)
        assertThat(wild.restBetween).isEqualTo(RoundsRules.REST_MAX)
        assertThat(wild.stepBell).isEqualTo(Bell("bowl_soft", strikes = 3))

        val empty = StageSpec.Rounds(steps = emptyList(), rounds = 0, restBetween = (-5).seconds).sanitized() as StageSpec.Rounds
        assertThat(empty.steps).containsExactly(RoundStep("", RoundsRules.DEFAULT_STEP))
        assertThat(empty.rounds).isEqualTo(RoundsRules.ROUNDS_MIN)
        assertThat(empty.restBetween).isEqualTo(Duration.ZERO)
        assertThat(StageSpec.Rounds(listOf(RoundStep("x", 200.milliseconds)), 2).sanitized().let { (it as StageSpec.Rounds).steps.single().duration })
            .isEqualTo(RoundsRules.STEP_MIN)
    }

    @Test
    fun convertTo_rounds_startsFromTheTimedLength_andBackToTimedKeepsTheTotal() {
        val rounds = StageSpec.Timed(45.seconds).convertTo(StageKind.ROUNDS) as StageSpec.Rounds
        assertThat(rounds.steps).containsExactly(RoundStep("", 45.seconds))
        assertThat(rounds.rounds).isEqualTo(RoundsRules.DEFAULT_ROUNDS)

        assertThat(vishuddhiNabhi.convertTo(StageKind.TIMED)).isEqualTo(StageSpec.Timed(130.seconds))
        assertThat(StageSpec.Timed(20.minutes).convertTo(StageKind.ROUNDS).let { (it as StageSpec.Rounds).steps.single().duration })
            .isEqualTo(RoundsRules.DEFAULT_STEP)
    }

    @Test
    fun summary_countsTheWholeBlockExactly() {
        val summary = sequence(stage(1, "VN", vishuddhiNabhi), stage(2, "Sit", StageSpec.Timed(5.minutes))).summary()

        assertThat(summary.total).isEqualTo(5.minutes + 130.seconds)
        assertThat(summary.isEstimate).isFalse()
        assertThat(summary.label()).isEqualTo("7 min 10 s")
    }

    // 50 Repeat stages of 108 rounds × 8 steps unrolled into ~48 000 stages, all saved on every change.
    @Test
    fun playedStages_countWhatTheExpanderPlays() {
        val block = StageSpec.Rounds(List(3) { RoundStep("s$it", 10.seconds) }, rounds = 4, restBetween = 5.seconds)
        assertThat(block.playedStages).isEqualTo(3 * 4 + 3)
        assertThat(RoundsExpander.expand(Stage(StageId.NEW, "", block, Bell("bowl_soft")))).hasSize(block.playedStages)
        assertThat(StageSpec.Timed(1.minutes).playedStages).isEqualTo(1)
        assertThat(SequenceRules.PLAYED_STAGES_MAX).isAtMost(1_000)
    }

    @Test
    fun fittedRounds_freezeASmallerPlanWithoutChangingTheSavedSequence() {
        val stored = sequence(stage(1, "VN", vishuddhiNabhi), stage(2, "Sit", StageSpec.Timed(4.minutes)))
        val fit = SitFit.preview(stored, SadhanaDepth.DAILY, 6.minutes)
        assertThat(fit).isNotNull()
        assertThat(fit!!.rounds).isEqualTo(2)
        val plan = stored.toSessionPlan(roundCaps = mapOf(1L to fit.rounds))
        assertThat(plan.stages.size).isLessThan(stored.toSessionPlan().stages.size)
        assertThat((stored.stages.first().spec as StageSpec.Rounds).rounds).isEqualTo(3)
    }
}
