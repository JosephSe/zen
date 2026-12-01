package dev.zen.feature.sequences.domain

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Validation bounds from plan 0001 §1.2 (R2, R6, R8). */
object SequenceRules {
    const val MIN_STAGES = 1
    const val MAX_STAGES = 50

    /**
     * Stages one sit may play once Repeat blocks are unrolled. The whole unrolled plan is saved on
     * every change in a sit (to survive process death), so 50 blocks of 108 × 8 must not get there.
     */
    const val PLAYED_STAGES_MAX = 1_000

    val TIMED_MIN: Duration = 5.seconds
    val TIMED_MAX: Duration = 4.hours
    val OPEN_MIN: Duration = Duration.ZERO
    val OPEN_MAX: Duration = 4.hours

    const val COUNT_MIN = 1
    const val COUNT_MAX = 216
    const val MIN_INTERVAL_MS_MIN = 500L
    const val MIN_INTERVAL_MS_MAX = 10_000L

    const val STRIKES_MIN = 1
    const val STRIKES_MAX = 3

    /** Used only for list/strip estimates; real breaths slow as prana internalizes. */
    val ESTIMATED_TIME_PER_COUNT: Duration = 30.seconds

    val PREP_OPTIONS: List<Duration> = listOf(Duration.ZERO, 5.seconds, 10.seconds, 15.seconds, 30.seconds)

    val TIMED_PRESETS: List<Duration> = listOf(1, 3, 5, 10, 15, 20, 30).map { it.minutes }
    val COUNT_PRESETS: List<Int> = listOf(3, 12, 14, 24, 36, 48, 72, 108)
    val MILESTONE_OPTIONS: List<Int> = listOf(0, 3, 6, 12, 24, 36)

    val DEFAULT_STAGE_DURATION: Duration = 5.minutes
    const val DEFAULT_COUNT_TARGET = 24
}

fun Bell.sanitized(): Bell = copy(
    soundId = soundId.ifBlank { "bowl_soft" },
    strikes = strikes.coerceIn(SequenceRules.STRIKES_MIN, SequenceRules.STRIKES_MAX),
)

fun StageSpec.sanitized(): StageSpec = when (this) {
    is StageSpec.Timed ->
        copy(
            duration = duration.coerceIn(SequenceRules.TIMED_MIN, SequenceRules.TIMED_MAX).wholeSeconds(),
            wave = wave?.sanitized(),
        )

    is StageSpec.Count -> {
        val target = targetCount.coerceIn(SequenceRules.COUNT_MIN, SequenceRules.COUNT_MAX)
        copy(
            targetCount = target,
            milestoneEvery = milestoneEvery.coerceIn(0, target),
            minIntervalMs = minIntervalMs.coerceIn(SequenceRules.MIN_INTERVAL_MS_MIN, SequenceRules.MIN_INTERVAL_MS_MAX),
            wave = wave?.sanitized(),
            autoCountFromWave = autoCountFromWave && wave != null,
            shortCount = shortCount?.coerceIn(SequenceRules.COUNT_MIN, target),
            deepCount = deepCount?.coerceIn(target, SequenceRules.COUNT_MAX),
        )
    }

    is StageSpec.OpenHorizon ->
        copy(
            minimumDuration = minimumDuration.coerceIn(SequenceRules.OPEN_MIN, SequenceRules.OPEN_MAX).wholeSeconds(),
            horizonBell = horizonBell?.sanitized(),
        )

    is StageSpec.Rounds ->
        copy(
            steps =
            steps
                .take(RoundsRules.STEPS_MAX)
                .map { it.copy(name = it.name.trim(), duration = it.duration.coerceIn(RoundsRules.STEP_MIN, RoundsRules.STEP_MAX).wholeSeconds()) }
                .ifEmpty { listOf(RoundStep("", RoundsRules.DEFAULT_STEP)) },
            rounds = rounds.coerceIn(RoundsRules.ROUNDS_MIN, RoundsRules.ROUNDS_MAX),
            restBetween = restBetween.coerceIn(Duration.ZERO, RoundsRules.REST_MAX).wholeSeconds(),
            stepBell = stepBell.sanitized(),
        )
}

fun Stage.sanitized(): Stage = copy(name = name.trim(), spec = spec.sanitized(), endBell = endBell.sanitized())

fun MeditationSequence.sanitized(): MeditationSequence {
    require(stages.size in SequenceRules.MIN_STAGES..SequenceRules.MAX_STAGES) {
        "A sequence needs ${SequenceRules.MIN_STAGES}..${SequenceRules.MAX_STAGES} stages, got ${stages.size}"
    }
    return copy(
        name = name.trim(),
        stages = stages.map { it.sanitized() },
        prepDuration = prepDuration.coerceIn(Duration.ZERO, 30.seconds).wholeSeconds(),
        startBell = startBell?.sanitized(),
        finalBell = finalBell.sanitized(),
    )
}

/**
 * Converts a stage spec when the user switches kind in the Spec sheet, carrying over the
 * duration where it has a sensible meaning. A Pranic Wave moves between Timed and Count;
 * `autoCountFromWave` always starts off again.
 */
fun StageSpec.convertTo(kind: StageKind): StageSpec {
    if (kind == this.kind) return this
    return when (kind) {
        StageKind.TIMED ->
            StageSpec.Timed(
                when (this) {
                    is StageSpec.OpenHorizon ->
                        minimumDuration.takeIf { it >= SequenceRules.TIMED_MIN } ?: SequenceRules.DEFAULT_STAGE_DURATION

                    is StageSpec.Rounds -> totalDuration.coerceIn(SequenceRules.TIMED_MIN, SequenceRules.TIMED_MAX)

                    else -> SequenceRules.DEFAULT_STAGE_DURATION
                },
                wave = waveConfig,
            )

        StageKind.COUNT -> StageSpec.Count(targetCount = SequenceRules.DEFAULT_COUNT_TARGET, wave = waveConfig)

        StageKind.OPEN_HORIZON ->
            StageSpec.OpenHorizon(
                minimumDuration =
                when (this) {
                    is StageSpec.Timed -> duration
                    else -> SequenceRules.DEFAULT_STAGE_DURATION
                },
            )

        StageKind.ROUNDS ->
            StageSpec.Rounds(
                steps = listOf(RoundStep("", (this as? StageSpec.Timed)?.duration?.takeIf { it <= RoundsRules.STEP_PRESETS.last() } ?: RoundsRules.DEFAULT_STEP)),
                rounds = RoundsRules.DEFAULT_ROUNDS,
            )
    }
}

private fun Duration.wholeSeconds(): Duration = inWholeSeconds.seconds
