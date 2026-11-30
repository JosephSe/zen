package dev.zen.feature.liminal.domain

import kotlin.math.sqrt
import kotlin.time.Duration

/** What the stillness gate says just before a Ghost Chime window opens (plan 0002 §5). */
sealed interface GateDecision {
    data object FireNow : GateDecision

    data class Defer(
        val by: Duration,
    ) : GateDecision
}

/**
 * Asked once per window, at its first pulse. [beginSampling] and [stopSampling] bracket the
 * minutes before it; both are idempotent and default to nothing for gates without a sensor.
 */
interface RemGate {
    fun beginSampling() {}

    /** Decides, and stops any sampling before returning. */
    suspend fun evaluateBeforeCue(): GateDecision

    fun stopSampling() {}
}

/** Nightstand placement: the phone does not feel the mattress, so every window opens on time. */
object NightstandPassthroughGate : RemGate {
    override suspend fun evaluateBeforeCue(): GateDecision = GateDecision.FireNow
}

/** One accelerometer reading, in m/s², stamped in `elapsedRealtime` milliseconds. */
data class AccelSample(
    val atElapsed: Long,
    val x: Float,
    val y: Float,
    val z: Float,
)

/**
 * Pure toss-and-turn detector. A low-pass filter tracks gravity (time constant [gravityTauMs]);
 * the high-pass remainder `|a − g|` is the movement, and any reading above [thresholdMs2] is a
 * gross body movement. Rolling over both jolts the mattress and tips the phone, and either shows
 * up here until the gravity estimate catches up. Not thread-safe: the gate serializes access.
 */
class StillnessDetector(
    private val thresholdMs2: Float = DEFAULT_THRESHOLD_MS2,
    private val gravityTauMs: Long = GRAVITY_TAU_MS,
) {
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var lastAt: Long? = null

    /** Largest `|a − g|` seen since [reset], for diagnostics and tests. */
    var peakDelta: Float = 0f
        private set

    /** Time of the latest reading above the threshold, `null` if none since [reset]. */
    var lastMovementAt: Long? = null
        private set

    var samples: Int = 0
        private set

    fun add(sample: AccelSample) {
        val previous = lastAt
        samples++
        lastAt = sample.atElapsed
        if (previous == null || sample.atElapsed < previous || sample.atElapsed - previous > MAX_GAP_MS) {
            // First reading, or the stream paused: re-seed gravity rather than report a jump.
            gx = sample.x
            gy = sample.y
            gz = sample.z
            return
        }
        val dx = sample.x - gx
        val dy = sample.y - gy
        val dz = sample.z - gz
        val delta = sqrt(dx * dx + dy * dy + dz * dz)
        if (delta > peakDelta) peakDelta = delta
        if (delta > thresholdMs2) lastMovementAt = sample.atElapsed
        val dt = (sample.atElapsed - previous).toFloat()
        val alpha = gravityTauMs / (gravityTauMs + dt)
        gx = alpha * gx + (1 - alpha) * sample.x
        gy = alpha * gy + (1 - alpha) * sample.y
        gz = alpha * gz + (1 - alpha) * sample.z
    }

    fun movedSince(fromElapsed: Long): Boolean = lastMovementAt?.let { it >= fromElapsed } == true

    fun reset() {
        lastAt = null
        peakDelta = 0f
        lastMovementAt = null
        samples = 0
    }

    companion object {
        /** Gross body movement (plan 0002 §5), far above a still phone's noise (≈ 0.02 m/s²). */
        const val DEFAULT_THRESHOLD_MS2 = 0.35f
        const val GRAVITY_TAU_MS = 1_000L
        const val MAX_GAP_MS = 5_000L
    }
}
