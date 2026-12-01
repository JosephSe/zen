package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HapticPatternsTest {
    @Test
    fun jyotiSwell_isTwoSecondSinusoidalRamp() {
        val swell = HapticPatterns.jyotiSwell
        assertThat(swell.timingsMs.toList()).containsExactlyElementsIn(List(20) { 100L })
        assertThat(swell.totalMs).isEqualTo(2_000L)

        val amps = swell.amplitudes.toList()
        assertThat(amps.first()).isEqualTo(20)
        assertThat(amps.last()).isEqualTo(25)
        assertThat(amps.max()).isAtLeast(160)
        assertThat(amps.max()).isAtMost(165)
        assertThat(amps.all { it in 1..255 }).isTrue()

        val peak = amps.indexOf(amps.max())
        assertThat(amps.subList(0, peak + 1)).isInOrder()
        assertThat(amps.subList(peak, amps.size).reversed()).isInOrder()
    }

    @Test
    fun fallbackWaveforms_haveMatchingSegmentsAndValidAmplitudes() {
        listOf(
            HapticPatterns.bellPulse,
            HapticPatterns.beadTickFallback,
            HapticPatterns.milestoneTickFallback,
            HapticPatterns.holdRampFallback,
        ).forEach { waveform ->
            assertThat(waveform.timingsMs.size).isEqualTo(waveform.amplitudes.size)
            assertThat(waveform.amplitudes.all { it in 0..255 }).isTrue()
        }
        assertThat(HapticPatterns.bellPulse.totalMs).isEqualTo(250L)
        assertThat(HapticPatterns.holdRampFallback.amplitudes.toList()).isInStrictOrder()
    }

    @Test
    fun breathWave_swellsOverTheWholeGlideAndMirrorsOnExhale() {
        val inhale = HapticPatterns.breathWave(10_250L, rising = true)
        assertThat(inhale.totalMs).isEqualTo(10_250L)
        assertThat(inhale.timingsMs.size).isEqualTo(103)
        assertThat(inhale.timingsMs.last()).isEqualTo(50L)
        assertThat(inhale.amplitudes.first()).isEqualTo(HapticPatterns.BREATH_MIN_AMPLITUDE)
        assertThat(inhale.amplitudes.last()).isEqualTo(HapticPatterns.BREATH_MAX_AMPLITUDE)
        assertThat(inhale.amplitudes.toList()).isInOrder()
        assertThat(inhale.amplitudes.all { it in 1..255 }).isTrue()

        val exhale = HapticPatterns.breathWave(10_250L, rising = false)
        assertThat(exhale.amplitudes.toList()).isEqualTo(inhale.amplitudes.reversed())
        assertThat(exhale.timingsMs.toList()).isEqualTo(inhale.timingsMs.toList())
    }
}
