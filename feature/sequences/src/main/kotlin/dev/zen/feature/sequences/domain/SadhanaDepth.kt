package dev.zen.feature.sequences.domain

import dev.zen.core.audio.BellCatalog
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** One-thumb Sadhana Depth Dial (plan 0003 §2.1), chosen at Start. */
enum class SadhanaDepth {
    SHORT,
    DAILY,
    DEEP,
}

/**
 * Pure, non-destructive depth scaling (plan 0003 §2.1). [scale] returns a copy for one sit; the
 * stored sequence is never touched.
 *
 * - `SHORT`: Timed stages of at least [SCALE_THRESHOLD] and OpenHorizon minimums × 0.65, rounded
 *   to the nearest 30 s and never below 1 min (unless saved shorter); Count stages of at least
 *   [MIN_SCALABLE_COUNT] beads go to `shortCount` (default `max(12, target / 2)`).
 * - `DAILY`: the saved values.
 * - `DEEP`: the same stages × 1.5, capped at the rule maximum; Count stages go to `deepCount`
 *   (default `target × 2`).
 *
 * Short ritual stages (Timed under 3 min, Count under 12 beads), Repeat blocks and prep keep their
 * saved values at every depth.
 */
object SadhanaScaler {
    const val SHORT_FACTOR = 0.65
    const val DEEP_FACTOR = 1.5
    const val MIN_SCALABLE_COUNT = 12
    val SCALE_THRESHOLD: Duration = 3.minutes
    val ROUNDING: Duration = 30.seconds
    val SHORT_FLOOR: Duration = 1.minutes

    fun isScalableCount(target: Int): Boolean = target >= MIN_SCALABLE_COUNT

    fun defaultShortCount(target: Int): Int = maxOf(MIN_SCALABLE_COUNT, target / 2).coerceAtMost(target)

    fun defaultDeepCount(target: Int): Int = (target * 2).coerceAtMost(SequenceRules.COUNT_MAX)

    /** The beads a Count stage asks for at [depth]. */
    fun targetFor(spec: StageSpec.Count, depth: SadhanaDepth): Int {
        val target = spec.targetCount
        if (!isScalableCount(target)) return target
        return when (depth) {
            SadhanaDepth.SHORT -> (spec.shortCount ?: defaultShortCount(target)).coerceIn(SequenceRules.COUNT_MIN, target)
            SadhanaDepth.DAILY -> target
            SadhanaDepth.DEEP -> (spec.deepCount ?: defaultDeepCount(target)).coerceIn(target, SequenceRules.COUNT_MAX)
        }
    }

    fun scale(sequence: MeditationSequence, depth: SadhanaDepth): MeditationSequence {
        if (depth == SadhanaDepth.DAILY) return sequence
        return sequence.copy(stages = sequence.stages.map { it.copy(spec = scale(it.spec, depth)) })
    }

    fun scale(spec: StageSpec, depth: SadhanaDepth): StageSpec = when (spec) {
        is StageSpec.Timed ->
            if (spec.duration < SCALE_THRESHOLD) spec else spec.copy(duration = scaleDuration(spec.duration, depth, SequenceRules.TIMED_MAX))

        is StageSpec.OpenHorizon -> spec.copy(minimumDuration = scaleDuration(spec.minimumDuration, depth, SequenceRules.OPEN_MAX))

        is StageSpec.Count -> {
            val target = targetFor(spec, depth)
            spec.copy(targetCount = target, milestoneEvery = spec.milestoneEvery.coerceAtMost(target))
        }

        // A Repeat block is a counted ritual: its steps, rounds and breaks play as saved.
        is StageSpec.Rounds -> spec
    }

    /** Stages [depth] alters, saved value → played value, for the Start sheet preview. */
    fun changes(sequence: MeditationSequence, depth: SadhanaDepth): List<DepthChange> = sequence.stages.mapIndexedNotNull { index, stage ->
        val scaled = scale(stage.spec, depth)
        when {
            scaled == stage.spec -> null

            stage.spec is StageSpec.Count && scaled is StageSpec.Count ->
                if (scaled.targetCount == stage.spec.targetCount) null else DepthChange.Beads(index, stage.name, stage.spec.targetCount, scaled.targetCount)

            else -> {
                val from = stage.spec.knownLength()
                val to = scaled.knownLength()
                if (from == to) null else DepthChange.Length(index, stage.name, from, to)
            }
        }
    }

    private fun StageSpec.knownLength(): Duration = when (this) {
        is StageSpec.Timed -> duration
        is StageSpec.OpenHorizon -> minimumDuration
        is StageSpec.Count -> Duration.ZERO
        is StageSpec.Rounds -> totalDuration
    }

    private fun scaleDuration(saved: Duration, depth: SadhanaDepth, max: Duration): Duration {
        if (saved <= Duration.ZERO) return saved
        return when (depth) {
            SadhanaDepth.SHORT -> maxOf(roundToHalfMinute(saved * SHORT_FACTOR), minOf(saved, SHORT_FLOOR))
            SadhanaDepth.DAILY -> saved
            SadhanaDepth.DEEP -> minOf(roundToHalfMinute(saved * DEEP_FACTOR), max)
        }
    }

    private fun roundToHalfMinute(duration: Duration): Duration {
        val step = ROUNDING.inWholeMilliseconds
        return ((duration.inWholeMilliseconds.toDouble() / step).roundToLong() * step).milliseconds
    }
}

/** One stage a Sadhana Depth alters; [stageName] may be blank ("Stage N" in the UI). */
sealed interface DepthChange {
    val index: Int
    val stageName: String

    data class Length(
        override val index: Int,
        override val stageName: String,
        val from: Duration,
        val to: Duration,
    ) : DepthChange

    data class Beads(
        override val index: Int,
        override val stageName: String,
        val from: Int,
        val to: Int,
    ) : DepthChange
}

/**
 * Ascending harmonic stage signatures (plan 0003 §2.2). With [MeditationSequence.harmonicProgression]
 * on, the bell that opens stage `n` (the start bell for stage 1, then each stage's end bell) plays
 * the `n`-th bowl of [BellCatalog.harmonicLadder], holding at the top bowl from the fourth stage on.
 * Strikes and haptics stay as configured; the closing bell, the last stage's own bell and horizon
 * whispers are unchanged, and a silent start stays silent.
 */
object HarmonicProgression {
    /** Ladder bowl for the opening of 0-indexed stage [stageIndex]. */
    fun bowlFor(stageIndex: Int): String = BellCatalog.harmonicLadder[stageIndex.coerceIn(0, BellCatalog.harmonicLadder.lastIndex)]

    fun apply(sequence: MeditationSequence): MeditationSequence {
        if (!sequence.harmonicProgression) return sequence
        val lastIndex = sequence.stages.lastIndex
        return sequence.copy(
            startBell = sequence.startBell?.copy(soundId = bowlFor(0)),
            stages =
            sequence.stages.mapIndexed { index, stage ->
                if (index == lastIndex) stage else stage.copy(endBell = stage.endBell.copy(soundId = bowlFor(index + 1)))
            },
        )
    }
}
