package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class DurationFormatterTest {
    @Test
    fun formatTimer_formatsSubHourAsMmSs() {
        assertThat(DurationFormatter.formatTimer(0.seconds)).isEqualTo("00:00")
        assertThat(DurationFormatter.formatTimer(5.seconds)).isEqualTo("00:05")
        assertThat(DurationFormatter.formatTimer(59.seconds)).isEqualTo("00:59")
        assertThat(DurationFormatter.formatTimer(60.seconds)).isEqualTo("01:00")
        assertThat(DurationFormatter.formatTimer(59.minutes + 59.seconds)).isEqualTo("59:59")
    }

    @Test
    fun formatTimer_formatsHourPlusAsHmmSs() {
        assertThat(DurationFormatter.formatTimer(1.hours)).isEqualTo("1:00:00")
        assertThat(DurationFormatter.formatTimer(2.hours + 5.minutes + 9.seconds)).isEqualTo("2:05:09")
    }

    @Test
    fun formatTimer_clampsNegativeDurationToZero() {
        assertThat(DurationFormatter.formatTimer((-5).seconds)).isEqualTo("00:00")
    }

    @Test
    fun formatCountdown_ceilsPartialSecondsAndClampsNegative() {
        assertThat(DurationFormatter.formatCountdown(4_001L)).isEqualTo("00:05")
        assertThat(DurationFormatter.formatCountdown(4_000L)).isEqualTo("00:04")
        assertThat(DurationFormatter.formatCountdown(1L)).isEqualTo("00:01")
        assertThat(DurationFormatter.formatCountdown(0L)).isEqualTo("00:00")
        assertThat(DurationFormatter.formatCountdown(-250L)).isEqualTo("00:00")
    }

    @Test
    fun formatCountUp_floorsPartialSecondsAndClampsNegative() {
        assertThat(DurationFormatter.formatCountUp(999L)).isEqualTo("00:00")
        assertThat(DurationFormatter.formatCountUp(1_000L)).isEqualTo("00:01")
        assertThat(DurationFormatter.formatCountUp(61_999L)).isEqualTo("01:01")
        assertThat(DurationFormatter.formatCountUp(-100L)).isEqualTo("00:00")
    }

    @Test
    fun formatCompactMinutes_formatsNaturalReadableDurations() {
        assertThat(DurationFormatter.formatCompactMinutes(0.seconds)).isEqualTo("0 s")
        assertThat(DurationFormatter.formatCompactMinutes(45.seconds)).isEqualTo("45 s")
        assertThat(DurationFormatter.formatCompactMinutes(20.minutes)).isEqualTo("20 min")
        assertThat(DurationFormatter.formatCompactMinutes(1.minutes + 30.seconds)).isEqualTo("1 min 30 s")
        assertThat(DurationFormatter.formatCompactMinutes(1.hours)).isEqualTo("1 h")
        assertThat(DurationFormatter.formatCompactMinutes(1.hours + 15.minutes)).isEqualTo("1 h 15 min")
    }
}
