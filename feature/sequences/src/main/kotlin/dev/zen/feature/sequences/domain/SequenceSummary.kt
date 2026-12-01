package dev.zen.feature.sequences.domain

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Duration overview for list cards and the editor header.
 *
 * @property total sum of Timed durations, estimated Count durations and OpenHorizon minimums.
 * @property isEstimate true when any Count stage contributes an estimate.
 * @property endsOpen true when any stage is open-ended (OpenHorizon).
 */
data class SequenceSummary(
    val total: Duration,
    val isEstimate: Boolean,
    val endsOpen: Boolean,
    val stageCount: Int,
) {
    /** `"20 min"`, `"~46 min + Open"`, `"45 s"`. */
    fun label(openSuffix: String = "Open"): String {
        val base =
            if (isEstimate) {
                "~" + formatRoundedMinutes(total)
            } else {
                formatExact(total)
            }
        return if (endsOpen) "$base + $openSuffix" else base
    }
}

fun StageSpec.estimatedDuration(): Duration = when (this) {
    is StageSpec.Timed -> duration
    is StageSpec.Count -> SequenceRules.ESTIMATED_TIME_PER_COUNT * targetCount
    is StageSpec.OpenHorizon -> minimumDuration
    is StageSpec.Rounds -> totalDuration
}

fun MeditationSequence.summary(): SequenceSummary = summarize(stages.map { it.spec })

fun summarize(specs: List<StageSpec>): SequenceSummary = SequenceSummary(
    total = specs.fold(Duration.ZERO) { acc, spec -> acc + spec.estimatedDuration() },
    isEstimate = specs.any { it is StageSpec.Count },
    endsOpen = specs.any { it is StageSpec.OpenHorizon },
    stageCount = specs.size,
)

/** Compact clock label for spec chips: `"5:00"`, `"1:02:03"`, `"0:45"`. */
fun formatClock(duration: Duration): String {
    val total = duration.inWholeSeconds.coerceAtLeast(0L)
    val h = total / 3_600L
    val m = (total % 3_600L) / 60L
    val s = total % 60L
    val ss = s.toString().padStart(2, '0')
    return if (h > 0L) "$h:${m.toString().padStart(2, '0')}:$ss" else "$m:$ss"
}

private fun formatRoundedMinutes(duration: Duration): String {
    if (duration < 1.minutes) return "${duration.inWholeSeconds} s"
    val minutes = (duration + 30.seconds).inWholeMinutes
    return formatHoursMinutes(minutes)
}

private fun formatExact(duration: Duration): String {
    val totalSeconds = duration.inWholeSeconds
    if (totalSeconds < 60L) return "$totalSeconds s"
    val seconds = totalSeconds % 60L
    val minutesLabel = formatHoursMinutes(totalSeconds / 60L)
    return if (seconds == 0L) minutesLabel else "$minutesLabel $seconds s"
}

private fun formatHoursMinutes(totalMinutes: Long): String {
    val h = totalMinutes / 60L
    val m = totalMinutes % 60L
    return when {
        h > 0L && m > 0L -> "$h h $m min"
        h > 0L -> "$h h"
        else -> "$m min"
    }
}
