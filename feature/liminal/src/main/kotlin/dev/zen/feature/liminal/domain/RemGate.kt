package dev.zen.feature.liminal.domain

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
