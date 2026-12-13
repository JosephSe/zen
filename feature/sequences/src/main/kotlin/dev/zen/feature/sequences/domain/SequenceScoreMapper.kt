package dev.zen.feature.sequences.domain

import dev.zen.core.designsystem.component.ScoreItem
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Truthful mixed-unit summary (plan 0004 §3.3, §6.3, U2.2).
 *
 * Timed/Repeat durations, Count targets, and OpenHorizon endings are never collapsed into a
 * fabricated single minute total.
 */
fun MeditationSequence.truthfulSummaryLabel(openRestLabel: String = "open rest"): String = truthfulSummaryLabel(stages.map { it.spec }, openRestLabel = openRestLabel)

fun truthfulSummaryLabel(
    specs: List<StageSpec>,
    openRestLabel: String = "open rest",
): String {
    val timedDuration =
        specs.fold(Duration.ZERO) { acc, spec ->
            acc +
                when (spec) {
                    is StageSpec.Timed -> spec.duration
                    is StageSpec.Rounds -> spec.totalDuration
                    is StageSpec.OpenHorizon -> spec.minimumDuration
                    is StageSpec.Count -> Duration.ZERO
                }
        }
    val totalBreaths = specs.sumOf { (it as? StageSpec.Count)?.targetCount ?: 0 }
    val hasOpen = specs.any { it is StageSpec.OpenHorizon }
    val hasTimedOrRounds = specs.any { it is StageSpec.Timed || it is StageSpec.Rounds }

    val parts = mutableListOf<String>()
    if (timedDuration > Duration.ZERO) {
        val durationText = formatTruthfulDuration(timedDuration)
        parts +=
            when {
                hasTimedOrRounds -> "$durationText timed"
                hasOpen -> "$durationText minimum"
                else -> durationText
            }
    }
    if (totalBreaths > 0) {
        parts += if (totalBreaths == 1) "1 breath" else "$totalBreaths breaths"
    }
    if (hasOpen) {
        parts += openRestLabel
    }
    return if (parts.isEmpty()) "0 min" else parts.joinToString(" + ")
}

/**
 * Builds truthful [ScoreItem] rows for [SequenceScore], preserving logical Repeat blocks and
 * surfacing muted `previous → new` previews when [depth] scales a stage without mutating the saved
 * [MeditationSequence].
 */
fun MeditationSequence.toScoreItems(
    depth: SadhanaDepth = SadhanaDepth.DAILY,
    unchangedRepeatNote: String? = null,
): List<ScoreItem> {
    val scaled = SadhanaScaler.scale(this, depth)
    return stages.mapIndexed { index, savedStage ->
        val previewSpec = scaled.stages[index].spec
        val savedSpec = savedStage.spec
        val stageName = savedStage.name.ifBlank { "Stage ${index + 1}" }
        val itemId = if (savedStage.id.isNew) "stage-$index" else "stage-${savedStage.id.value}"

        when (previewSpec) {
            is StageSpec.Timed -> {
                val prev = (savedSpec as? StageSpec.Timed)?.takeIf { it.duration != previewSpec.duration }
                ScoreItem.Timed(
                    id = itemId,
                    name = stageName,
                    durationLabel = formatTruthfulDuration(previewSpec.duration),
                    durationSeconds = previewSpec.duration.inWholeSeconds,
                    previousDurationLabel = prev?.let { formatTruthfulDuration(it.duration) },
                    hasWave = previewSpec.wave != null,
                )
            }

            is StageSpec.Count -> {
                val prev = (savedSpec as? StageSpec.Count)?.takeIf { it.targetCount != previewSpec.targetCount }
                ScoreItem.Count(
                    id = itemId,
                    name = stageName,
                    targetCount = previewSpec.targetCount,
                    countLabel = formatBreathCount(previewSpec.targetCount),
                    previousCountLabel = prev?.let { formatBreathCount(it.targetCount) },
                    hasWave = previewSpec.wave != null,
                    autoCountFromWave = previewSpec.countsFromWave,
                )
            }

            is StageSpec.OpenHorizon -> {
                val prev = (savedSpec as? StageSpec.OpenHorizon)?.takeIf { it.minimumDuration != previewSpec.minimumDuration }
                ScoreItem.OpenHorizon(
                    id = itemId,
                    name = stageName,
                    minimumLabel = formatOpenMinimum(previewSpec.minimumDuration),
                    previousMinimumLabel = prev?.let { formatOpenMinimum(it.minimumDuration) },
                )
            }

            is StageSpec.Rounds -> {
                val stepLines =
                    previewSpec.steps.mapIndexed { stepIdx, step ->
                        val stepName = step.name.trim().ifBlank { "Step ${stepIdx + 1}" }
                        "$stepName · ${formatTruthfulDuration(step.duration)}"
                    }
                val breakLabel =
                    previewSpec.restBetween
                        .takeIf { it > Duration.ZERO }
                        ?.let { "Break · ${formatTruthfulDuration(it)}" }
                ScoreItem.Repeat(
                    id = itemId,
                    name = stageName,
                    rounds = previewSpec.rounds,
                    stepLines = stepLines,
                    breakLabel = breakLabel,
                    totalLabel = "${formatTruthfulDuration(previewSpec.totalDuration)} total",
                    unchangedNote = if (depth != SadhanaDepth.DAILY) unchangedRepeatNote else null,
                )
            }
        }
    }
}

private fun formatBreathCount(count: Int): String = if (count == 1) "1 breath" else "$count breaths"

private fun formatOpenMinimum(minimum: Duration): String = if (minimum <= Duration.ZERO) "open" else "min ${formatTruthfulDuration(minimum)} → open"

fun formatTruthfulDuration(duration: Duration): String {
    val totalSeconds = duration.inWholeSeconds.coerceAtLeast(0L)
    if (totalSeconds < 60L) return "$totalSeconds s"
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return buildString {
        if (hours > 0L) append("$hours h")
        if (minutes > 0L) {
            if (isNotEmpty()) append(' ')
            append("$minutes min")
        }
        if (seconds > 0L && hours == 0L) {
            if (isNotEmpty()) append(' ')
            append("$seconds s")
        }
    }.ifEmpty { "0 s" }
}
