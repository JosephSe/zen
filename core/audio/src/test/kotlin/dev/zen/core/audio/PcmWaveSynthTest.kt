package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.PranicWaveTiming
import dev.zen.core.common.WavePhase
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class PcmWaveSynthTest {
    private val timing =
        PranicWaveTiming(
            inhaleMs = 2_000L,
            crownHoldMs = 1_000L,
            exhaleMs = 2_000L,
            rootHoldMs = 500L,
            lengtheningPctPerSixCycles = 0f,
            maxScaleFactor = 1.30f,
        )

    private fun render(synth: PcmWaveSynth, ms: Long): ShortArray {
        val out = ShortArray((ms * SR / 1_000L).toInt())
        // Odd chunk sizes prove that rendering is continuous across buffer boundaries.
        var offset = 0
        val chunk = ShortArray(457)
        while (offset < out.size) {
            val n = minOf(chunk.size, out.size - offset)
            synth.render(chunk, n)
            chunk.copyInto(out, offset, 0, n)
            offset += n
        }
        return out
    }

    private fun ShortArray.slice(fromMs: Long, toMs: Long) = copyOfRange((fromMs * SR / 1_000L).toInt(), (toMs * SR / 1_000L).toInt())

    /** Largest step a smooth fundamental + fifth can take at full envelope; anything above is a click. */
    private fun smoothStepBound(peak: Float): Double {
        val radiansPerSample = 2 * PI / SR
        val slope = (1 - PcmWaveSynth.FIFTH_LEVEL) * PcmWaveSynth.HIGH_HZ + PcmWaveSynth.FIFTH_LEVEL * PcmWaveSynth.HIGH_HZ * PcmWaveSynth.FIFTH_RATIO
        return peak * Short.MAX_VALUE * slope * radiansPerSample * 1.05 + 2
    }

    @Test
    fun fundamental_glidesBetween144And216WithCosineEase() {
        assertThat(PcmWaveSynth.fundamentalHz(WavePhase.INHALE, 0f)).isWithin(1e-9).of(144.0)
        assertThat(PcmWaveSynth.fundamentalHz(WavePhase.INHALE, 0.5f)).isWithin(1e-6).of(180.0)
        assertThat(PcmWaveSynth.fundamentalHz(WavePhase.INHALE, 1f)).isWithin(1e-9).of(216.0)
        assertThat(PcmWaveSynth.fundamentalHz(WavePhase.CROWN_HOLD, 0.3f)).isWithin(1e-9).of(216.0)
        assertThat(PcmWaveSynth.fundamentalHz(WavePhase.EXHALE, 0f)).isWithin(1e-9).of(216.0)
        assertThat(PcmWaveSynth.fundamentalHz(WavePhase.EXHALE, 1f)).isWithin(1e-9).of(144.0)
        assertThat(PcmWaveSynth.fundamentalHz(WavePhase.ROOT_HOLD, 0.3f)).isWithin(1e-9).of(144.0)
        // Cosine ease: the glide starts and ends with zero slope.
        assertThat(PcmWaveSynth.fundamentalHz(WavePhase.INHALE, 0.01f) - 144.0).isLessThan(0.02)
    }

    @Test
    fun measuredPitch_matchesTheGlideEndpoints() {
        val long = timing.copy(inhaleMs = 30_000L, exhaleMs = 30_000L)
        val pcm = render(PcmWaveSynth(long, peak = 0.5f, fifthLevel = 0f), 61_000L)

        assertThat(pitchHz(pcm.slice(300, 700))).isWithin(2.0).of(144.0)
        assertThat(pitchHz(pcm.slice(29_300, 29_700))).isWithin(2.0).of(216.0)
        // Exhale starts after the 1 s crown hold, at 31 s.
        assertThat(pitchHz(pcm.slice(31_300, 31_700))).isWithin(2.0).of(216.0)
        assertThat(pitchHz(pcm.slice(60_300, 60_700))).isWithin(2.0).of(144.0)
    }

    @Test
    fun holds_areExactlySilent() {
        val pcm = render(PcmWaveSynth(timing, peak = 0.5f), 2 * 5_500L)
        listOf(2_000L to 3_000L, 5_000L to 5_500L, 7_500L to 8_500L, 10_500L to 11_000L).forEach { (from, to) ->
            assertThat(pcm.slice(from, to).all { it == 0.toShort() }).isTrue()
        }
        // …and the glides are audible.
        assertThat(pcm.slice(500, 1_500).maxOf { abs(it.toInt()) }).isGreaterThan(10_000)
    }

    @Test
    fun phaseEdges_fadeToSilenceSoNothingClicks() {
        val peak = 0.5f
        val pcm = render(PcmWaveSynth(timing, peak = peak), 2 * 5_500L)

        val maxStep = (1 until pcm.size).maxOf { abs(pcm[it] - pcm[it - 1]) }
        assertThat(maxStep.toDouble()).isAtMost(smoothStepBound(peak))

        // Within ±5 ms of every phase edge the signal is under 1 % of peak.
        val edgesMs = listOf(0L, 2_000L, 3_000L, 5_000L, 5_500L, 7_500L, 8_500L, 10_500L)
        edgesMs.forEach { edge ->
            val window = pcm.slice((edge - 5).coerceAtLeast(0L), edge + 5)
            assertThat(window.maxOf { abs(it.toInt()) }).isAtMost((0.01 * peak * Short.MAX_VALUE).toInt())
        }
    }

    @Test
    fun zeroLengthHolds_stillJoinSmoothly() {
        val peak = 0.5f
        val noHolds = timing.copy(crownHoldMs = 0L, rootHoldMs = 0L)
        val pcm = render(PcmWaveSynth(noHolds, peak = peak), 8_000L)
        val maxStep = (1 until pcm.size).maxOf { abs(pcm[it] - pcm[it - 1]) }
        assertThat(maxStep.toDouble()).isAtMost(smoothStepBound(peak))
    }

    @Test
    fun startingMidGlide_rampsInWithoutAClick() {
        val peak = 0.5f
        val synth = PcmWaveSynth(timing, startAtMs = 1_000L, peak = peak)
        assertThat(synth.positionMs).isEqualTo(1_000L)
        val pcm = render(synth, 1_000L)

        assertThat(pcm.first()).isEqualTo(0.toShort())
        val maxStep = (1 until pcm.size).maxOf { abs(pcm[it] - pcm[it - 1]) }
        assertThat(maxStep.toDouble()).isAtMost(smoothStepBound(peak))
        assertThat(synth.positionMs).isEqualTo(2_000L)
    }

    @Test
    fun synth_followsTheLengtheningCurve() {
        val slowing = timing.copy(crownHoldMs = 0L, rootHoldMs = 0L, lengtheningPctPerSixCycles = 5f)
        // Cycles 0..5 last 4 s each; cycle 6 starts at 24 s and its inhale lasts 2.1 s.
        val pcm = render(PcmWaveSynth(slowing, startAtMs = 24_000L, peak = 0.5f), 4_200L)
        val edge = pcm.slice(2_095, 2_105)
        assertThat(edge.maxOf { abs(it.toInt()) }).isAtMost((0.01 * 0.5 * Short.MAX_VALUE).toInt())
        assertThat(pcm.slice(1_000, 1_100).maxOf { abs(it.toInt()) }).isGreaterThan(10_000)
    }

    private fun pitchHz(window: ShortArray): Double {
        var crossings = 0
        for (i in 1 until window.size) {
            if ((window[i - 1] < 0) != (window[i] < 0)) crossings++
        }
        return crossings / 2.0 / (window.size.toDouble() / SR)
    }

    private companion object {
        const val SR = PcmWaveSynth.SAMPLE_RATE_HZ
    }
}
