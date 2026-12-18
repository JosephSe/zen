package dev.zen.core.audio

import dev.zen.core.common.PranicWaveMath
import dev.zen.core.common.PranicWaveTiming
import dev.zen.core.common.WavePhase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure 16-bit mono PCM generator for the Organic Pranic Wave (plan 0003 §1.2): a warm
 * fundamental plus a fifth that glides `144 → 216 Hz` on the inhale and `216 → 144 Hz` on the
 * exhale (cosine ease), with silent holds.
 *
 * Click-free by construction: the oscillators are phase-continuous (frequency changes only
 * their increment), every glide fades in and out with a raised cosine so phase edges sit at
 * zero amplitude, and a fresh synth (start or resume) ramps in over [START_RAMP_MS].
 *
 * Not thread-safe; one synth belongs to one playback thread.
 */
class PcmWaveSynth(
    private val timing: PranicWaveTiming,
    startAtMs: Long = 0L,
    /** Peak amplitude as a fraction of full scale (`0..1`), gain included. */
    private val peak: Float = DEFAULT_PEAK,
    private val fifthLevel: Float = FIFTH_LEVEL,
    private val sampleRate: Int = SAMPLE_RATE_HZ,
    private val lockedCarrierHz: Double? = null,
) {
    private val samplesPerMs = sampleRate / 1_000.0
    private val startRampSamples = (START_RAMP_MS * samplesPerMs).toLong()

    private var cycle: Int
    private var phase: WavePhase
    private var phaseSamples: Long
    private var sampleInPhase: Long
    private var fadeSamples: Long
    private var rendered = 0L
    private var oscFundamental = 0.0
    private var oscFifth = 0.0

    /** Wave-time of the next sample to render. */
    private var positionSamples: Long

    @Volatile private var fadeOutTotalSamples: Long = 0L
    private var fadeOutElapsedSamples: Long = 0L

    /** Returns `true` once a requested fade-out has smoothly reached zero amplitude. */
    val fadeOutFinished: Boolean
        get() = fadeOutTotalSamples > 0L && fadeOutElapsedSamples >= fadeOutTotalSamples

    /**
     * Begins a click-free raised-cosine fade-out over [fadeMs] (plan 0004 §3.5: 120 ms preview
     * release fade). Safe to call from another thread.
     */
    fun beginFadeOut(fadeMs: Long) {
        if (fadeOutTotalSamples <= 0L) {
            fadeOutTotalSamples = toSamples(fadeMs.coerceAtLeast(1L)).coerceAtLeast(1L)
        }
    }

    init {
        val position = PranicWaveMath.positionAt(timing, startAtMs)
        cycle = position.cycle
        phase = position.phase
        phaseSamples = toSamples(position.phaseDurationMs)
        sampleInPhase = toSamples(position.phaseElapsedMs)
        fadeSamples = fadeFor(phaseSamples)
        positionSamples = toSamples(startAtMs.coerceAtLeast(0L))
    }

    val positionMs: Long get() = (positionSamples / samplesPerMs).toLong()

    /** Fills `out[0 until count]` with the next [count] samples. */
    fun render(out: ShortArray, count: Int = out.size) {
        require(count in 0..out.size) { "count out of range" }
        for (i in 0 until count) {
            while (sampleInPhase >= phaseSamples) nextPhase()
            val progress = sampleInPhase.toFloat() / phaseSamples
            val frequency = lockedCarrierHz ?: fundamentalHz(phase, progress)
            val envelope =
                when (phase) {
                    WavePhase.INHALE, WavePhase.EXHALE -> edgeEnvelope(sampleInPhase, phaseSamples, fadeSamples)
                    WavePhase.CROWN_HOLD, WavePhase.ROOT_HOLD -> 0.0
                }
            val ramp = if (rendered < startRampSamples) raisedCosine(rendered.toDouble() / startRampSamples) else 1.0
            val fadeOut =
                if (fadeOutTotalSamples > 0L) {
                    val remaining = (fadeOutTotalSamples - fadeOutElapsedSamples).coerceAtLeast(0L)
                    fadeOutElapsedSamples++
                    if (remaining <= 0L) 0.0 else raisedCosine(remaining.toDouble() / fadeOutTotalSamples)
                } else {
                    1.0
                }
            val voice = (1 - fifthLevel) * sin(oscFundamental) + fifthLevel * sin(oscFifth)
            out[i] = (peak * envelope * ramp * fadeOut * voice * Short.MAX_VALUE).roundToInt().coerceIn(-Short.MAX_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

            oscFundamental = (oscFundamental + TWO_PI * frequency / sampleRate) % TWO_PI
            oscFifth = (oscFifth + TWO_PI * frequency * FIFTH_RATIO / sampleRate) % TWO_PI
            sampleInPhase++
            positionSamples++
            rendered++
        }
    }

    private fun nextPhase() {
        val next = (phase.ordinal + 1) % WavePhase.entries.size
        if (next == 0) cycle++
        phase = WavePhase.entries[next]
        phaseSamples = toSamples(PranicWaveMath.phaseDurationMs(timing, cycle, phase))
        sampleInPhase = 0L
        fadeSamples = fadeFor(phaseSamples)
    }

    private fun toSamples(ms: Long): Long = (ms * samplesPerMs).toLong()

    private fun fadeFor(samples: Long): Long = min((EDGE_FADE_MS * samplesPerMs).toLong(), (samples * EDGE_FADE_FRACTION).toLong()).coerceAtLeast(1L)

    companion object {
        const val SAMPLE_RATE_HZ = 24_000
        const val LOW_HZ = 144.0
        const val HIGH_HZ = 216.0

        /** A perfect fifth above the fundamental. */
        const val FIFTH_RATIO = 1.5
        const val FIFTH_LEVEL = 0.3f
        const val DEFAULT_PEAK = 0.35f

        /** Raised-cosine fade at each end of a glide: the shorter of this and [EDGE_FADE_FRACTION] of the glide. */
        const val EDGE_FADE_MS = 1_200L
        const val EDGE_FADE_FRACTION = 0.2
        const val START_RAMP_MS = 30L

        private const val TWO_PI = 2 * PI

        /** Cosine-eased fundamental; holds rest at the pitch the previous glide reached. */
        fun fundamentalHz(phase: WavePhase, progress: Float): Double {
            val ease = raisedCosine(progress.toDouble().coerceIn(0.0, 1.0))
            return when (phase) {
                WavePhase.INHALE -> LOW_HZ + (HIGH_HZ - LOW_HZ) * ease
                WavePhase.CROWN_HOLD -> HIGH_HZ
                WavePhase.EXHALE -> HIGH_HZ - (HIGH_HZ - LOW_HZ) * ease
                WavePhase.ROOT_HOLD -> LOW_HZ
            }
        }

        /** `0` at both ends of a phase, rising to `1` over [fade] samples. */
        fun edgeEnvelope(sample: Long, total: Long, fade: Long): Double = when {
            sample < fade -> raisedCosine(sample.toDouble() / fade)
            total - sample < fade -> raisedCosine((total - sample).toDouble() / fade)
            else -> 1.0
        }

        /** `0 → 1` with zero slope at both ends. */
        fun raisedCosine(x: Double): Double = 0.5 - 0.5 * cos(PI * x)
    }
}
