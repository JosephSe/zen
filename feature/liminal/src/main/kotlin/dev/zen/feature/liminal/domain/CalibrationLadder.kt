package dev.zen.feature.liminal.domain

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The pillow-side whisper-floor ladder (plan 0002 §3.2): after [LEAD_IN] of silence, one totem
 * pulse every [PULSE_INTERVAL], rising +3 dB from −54 dB to −6 dB, until the listener taps.
 */
object CalibrationLadder {
    val LEAD_IN: Duration = 3.seconds
    val PULSE_INTERVAL: Duration = 2_800.milliseconds

    /**
     * A tap this soon after a new pulse starts is credited to the previous pulse: the new one is
     * still inside its fade-in, so the listener must have been reacting to the one before.
     */
    val REACTION_GRACE: Duration = 700.milliseconds

    /** `[-54, -51, …, -9, -6]` dBFS. */
    val stepsDb: List<Float> = (-54..-6 step 3).map { it.toFloat() }

    /**
     * The level a tap captures while pulse [stepIndex] plays; [withinReactionGrace] is true during
     * the first [REACTION_GRACE] of that pulse.
     */
    fun capturedLevelDb(stepIndex: Int, withinReactionGrace: Boolean): Float {
        val index = if (stepIndex > 0 && withinReactionGrace) stepIndex - 1 else stepIndex
        return stepsDb[index.coerceIn(stepsDb.indices)]
    }
}
