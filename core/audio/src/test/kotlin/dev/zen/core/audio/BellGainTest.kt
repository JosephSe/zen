package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BellGainTest {
    @Test
    fun perceptual_isSquareOfFraction_andClamped() {
        assertThat(BellGain.perceptual(100f)).isWithin(1e-6f).of(1f)
        assertThat(BellGain.perceptual(50f)).isWithin(1e-6f).of(0.25f)
        assertThat(BellGain.perceptual(1f)).isWithin(1e-9f).of(0.0001f)
        assertThat(BellGain.perceptual(0f)).isWithin(1e-9f).of(BellGain.perceptual(0.1f))
        assertThat(BellGain.perceptual(250f)).isWithin(1e-6f).of(1f)
    }

    @Test
    fun decibels_mapsWhisperRange() {
        assertThat(BellGain.decibels(0f)).isWithin(1e-6f).of(1f)
        assertThat(BellGain.decibels(-20f)).isWithin(1e-6f).of(0.1f)
        assertThat(BellGain.decibels(-54f)).isWithin(1e-5f).of(0.0019953f)
        assertThat(BellGain.decibels(-90f)).isWithin(1e-7f).of(BellGain.decibels(-54f))
        assertThat(BellGain.decibels(6f)).isWithin(1e-6f).of(1f)
    }

    @Test
    fun of_combinesPerceptualAndAttenuation() {
        val gain = BellGain.of(BellPlaybackSettings(volumePct = 50f, attenuationDb = -20f))
        assertThat(gain).isWithin(1e-6f).of(0.025f)
    }

    @Test
    fun raisedCosine_isSmoothAndMonotonic() {
        assertThat(BellGain.raisedCosine(0f)).isWithin(1e-6f).of(0f)
        assertThat(BellGain.raisedCosine(0.5f)).isWithin(1e-6f).of(0.5f)
        assertThat(BellGain.raisedCosine(1f)).isWithin(1e-6f).of(1f)
        val samples = (0..20).map { BellGain.raisedCosine(it / 20f) }
        assertThat(samples).isInOrder()
    }
}
