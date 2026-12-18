package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HarmonicLockTest {
    @Test
    fun snapsToJustIntervalsInsideTheCarrierRange() {
        assertThat(HarmonicLock.nearest(155.6)).isWithin(0.05).of(155.6)
        assertThat(HarmonicLock.nearest(174.0)).isWithin(0.05).of(174.0)
        assertThat(HarmonicLock.nearest(256.0, 192.0)).isWithin(0.05).of(192.0)
    }

    @Test
    fun handoffStepStaysBelowMinus70Dbfs() {
        val hz = 174.0
        val wave = HarmonicLock.tone(hz, 500)
        val step = 2.0 * Math.PI * hz / PcmWaveSynth.SAMPLE_RATE_HZ
        val fade = (PcmWaveSynth.SAMPLE_RATE_HZ * 0.4).toInt()
        val bowl = HarmonicLock.tone(hz, 500, phase = (wave.size - fade) * step)
        val joined = HarmonicLock.handoff(wave, bowl)
        val pure = HarmonicLock.tone(hz, 800)
        fun peakStep(pcm: ShortArray) = (1 until pcm.size).maxOf { kotlin.math.abs(pcm[it] - pcm[it - 1]) }
        assertThat(peakStep(joined)).isAtMost(peakStep(pure) + 2)
    }
}
