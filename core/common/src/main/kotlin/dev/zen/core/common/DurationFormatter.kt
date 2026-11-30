package dev.zen.core.common

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

object DurationFormatter {
    fun formatTimer(duration: Duration): String {
        val totalSeconds = duration.inWholeSeconds.coerceAtLeast(0L)
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        val mm = minutes.toString().padStart(2, '0')
        val ss = seconds.toString().padStart(2, '0')
        return if (hours > 0L) {
            "$hours:$mm:$ss"
        } else {
            "$mm:$ss"
        }
    }

    fun formatCountdown(remainingMs: Long): String {
        val clampedMs = remainingMs.coerceAtLeast(0L)
        val ceilSeconds = (clampedMs + 999L) / 1_000L
        return formatTimer(ceilSeconds.seconds)
    }

    fun formatCountUp(elapsedMs: Long): String {
        val clampedMs = elapsedMs.coerceAtLeast(0L)
        val floorSeconds = clampedMs / 1_000L
        return formatTimer(floorSeconds.seconds)
    }

    fun formatCompactMinutes(duration: Duration): String {
        val totalSeconds = duration.inWholeSeconds.coerceAtLeast(0L)
        if (totalSeconds == 0L) return "0 s"
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L && minutes > 0L -> "$hours h $minutes min"
            hours > 0L -> "$hours h"
            minutes > 0L && seconds > 0L -> "$minutes min $seconds s"
            minutes > 0L -> "$minutes min"
            else -> "$seconds s"
        }
    }
}
