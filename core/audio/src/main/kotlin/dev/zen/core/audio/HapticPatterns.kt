package dev.zen.core.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** A `VibrationEffect.createWaveform` description (fallback when composition primitives are unsupported). */
data class Waveform(
    val timingsMs: LongArray,
    /** `0..255` per segment. */
    val amplitudes: IntArray,
) {
    val totalMs: Long get() = timingsMs.sum()

    override fun equals(other: Any?): Boolean = other is Waveform && timingsMs.contentEquals(other.timingsMs) && amplitudes.contentEquals(other.amplitudes)

    override fun hashCode(): Int = 31 * timingsMs.contentHashCode() + amplitudes.contentHashCode()
}

/** Pure haptic vocabulary (plan §7.1), tuned for the Pixel 9 Pro XL linear actuator. */
object HapticPatterns {
    const val BEAD_TICK_SCALE = 0.55f
    const val MILESTONE_FIRST_SCALE = 0.55f
    const val MILESTONE_SECOND_SCALE = 0.80f
    const val MILESTONE_GAP_MS = 70
    const val HOLD_RAMP_SCALE = 0.6f

    const val SWELL_STEPS = 20
    const val SWELL_STEP_MS = 100L
    const val SWELL_START = 20
    const val SWELL_PEAK = 165
    const val SWELL_END = 25

    /**
     * Jyoti-safe swell: 20 × 100 ms smooth sinusoidal ramp `20 → 165 → 25` (2 s), strong enough
     * to be felt through legs, cushion or mattress while the ears are sealed.
     */
    val jyotiSwell: Waveform =
        Waveform(
            timingsMs = LongArray(SWELL_STEPS) { SWELL_STEP_MS },
            amplitudes =
            IntArray(SWELL_STEPS) { i ->
                val x = i / (SWELL_STEPS - 1).toDouble()
                val base = if (x <= 0.5) SWELL_START else SWELL_END
                (base + (SWELL_PEAK - base) * sin(PI * x)).roundToInt()
            },
        )

    /** How long [jyotiSwell] plays. */
    const val JYOTI_SWELL_MS = SWELL_STEPS * SWELL_STEP_MS

    const val BELL_PULSE_MS = 250L

    /** Gentle 250 ms bell pulse. */
    val bellPulse: Waveform = Waveform(longArrayOf(BELL_PULSE_MS), intArrayOf(110))

    /** Fallback for `PRIMITIVE_LOW_TICK` bead clicks: a 6 ms tap. */
    val beadTickFallback: Waveform = Waveform(longArrayOf(6L), intArrayOf(140))

    /** Fallback for the two-tick milestone. */
    val milestoneTickFallback: Waveform = Waveform(longArrayOf(6L, MILESTONE_GAP_MS.toLong(), 6L), intArrayOf(140, 0, 210))

    /** Fallback for `PRIMITIVE_SLOW_RISE`: 10 × 50 ms rising ramp. */
    val holdRampFallback: Waveform =
        Waveform(
            timingsMs = LongArray(10) { 50L },
            amplitudes = IntArray(10) { i -> 30 + i * 16 },
        )

    const val BREATH_STEP_MS = 100L
    const val BREATH_MIN_AMPLITUDE = 8
    const val BREATH_MAX_AMPLITUDE = 72

    /**
     * Pranic Wave haptic sync: a soft swell over one glide, in [BREATH_STEP_MS] steps (the last
     * step takes the remainder). Rising (inhale) eases `8 → 72` with a raised cosine; falling
     * (exhale) mirrors it, so the breath is felt growing toward the crown and ebbing to the root.
     */
    fun breathWave(durationMs: Long, rising: Boolean): Waveform {
        require(durationMs > 0L) { "durationMs must be > 0" }
        val steps = ((durationMs + BREATH_STEP_MS - 1) / BREATH_STEP_MS).toInt()
        val timings = LongArray(steps) { i -> if (i < steps - 1) BREATH_STEP_MS else durationMs - BREATH_STEP_MS * (steps - 1) }
        val amplitudes =
            IntArray(steps) { i ->
                val x = if (steps == 1) 1.0 else i / (steps - 1).toDouble()
                val ease = 0.5 - 0.5 * cos(PI * (if (rising) x else 1 - x))
                (BREATH_MIN_AMPLITUDE + (BREATH_MAX_AMPLITUDE - BREATH_MIN_AMPLITUDE) * ease).roundToInt()
            }
        return Waveform(timings, amplitudes)
    }
}
