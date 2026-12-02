package dev.zen.feature.sequences.domain

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Bounds for [StageSpec.Rounds] (Repeat blocks such as Vishuddhi–Nabhi Kriya). */
object RoundsRules {
    const val STEPS_MIN = 1
    const val STEPS_MAX = 8
    const val ROUNDS_MIN = 1
    const val ROUNDS_MAX = 108
    const val DEFAULT_ROUNDS = 3

    val STEP_MIN: Duration = 1.seconds
    val STEP_MAX: Duration = 1.hours
    val REST_MAX: Duration = 10.minutes
    val DEFAULT_STEP: Duration = 30.seconds
    val STEP_PRESETS: List<Duration> = listOf(5, 10, 15, 20, 30, 45, 60).map { it.seconds }
    val REST_PRESETS: List<Duration> = listOf(0, 5, 10, 15, 30, 60).map { it.seconds }
    val ROUNDS_PRESETS: List<Int> = listOf(3, 6, 9, 12, 24, 36)
}

/** How many stages this plays once Repeat blocks are unrolled ([RoundsExpander]): every step of every round, and the breaks. */
val StageSpec.playedStages: Int
    get() = when (this) {
        is StageSpec.Rounds -> steps.size * rounds + if (restBetween > Duration.ZERO) rounds - 1 else 0
        else -> 1
    }

/** How many stages a sit of this sequence plays, at any depth: Repeat blocks play as saved. */
val MeditationSequence.playedStages: Int
    get() = stages.sumOf { it.spec.playedStages }

/**
 * Unrolls Repeat blocks for one sit. Each step becomes a Timed stage named `"<step> r/N"` (just
 * `"<step>"` for a single round), each break a Timed stage named `"Break"`. Every change inside the
 * block rings [StageSpec.Rounds.stepBell]; the last step of the last round keeps the saved stage's
 * end bell, so the bell that opens the next stage (or the final bell) is unchanged. All pieces keep
 * the saved stage's id.
 */
object RoundsExpander {
    const val BREAK_NAME = "Break"

    fun expand(stages: List<Stage>): List<Stage> = stages.flatMap(::expand)

    fun expand(stage: Stage): List<Stage> {
        val spec = stage.spec as? StageSpec.Rounds ?: return listOf(stage)
        val pieces = mutableListOf<Stage>()
        for (round in 1..spec.rounds) {
            spec.steps.forEachIndexed { index, step ->
                val name = step.name.trim().ifBlank { "Step ${index + 1}" }
                val label = if (spec.rounds > 1) "$name $round/${spec.rounds}" else name
                pieces += Stage(stage.id, label, StageSpec.Timed(step.duration), spec.stepBell)
            }
            if (round < spec.rounds && spec.restBetween > Duration.ZERO) {
                pieces += Stage(stage.id, BREAK_NAME, StageSpec.Timed(spec.restBetween), spec.stepBell)
            }
        }
        if (pieces.isEmpty()) return listOf(stage.copy(spec = StageSpec.Timed(spec.totalDuration.coerceAtLeast(RoundsRules.STEP_MIN))))
        pieces[pieces.lastIndex] = pieces.last().copy(endBell = stage.endBell)
        return pieces
    }
}
