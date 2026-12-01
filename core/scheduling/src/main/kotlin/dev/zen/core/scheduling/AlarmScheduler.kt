package dev.zen.core.scheduling

import android.app.PendingIntent
import android.content.Intent
import kotlinx.coroutines.flow.StateFlow

/**
 * One exact wake-up (plan §6.1).
 *
 * [operationIntent] is an explicit broadcast to the owning feature's receiver; the scheduler adds
 * [token] and [sequenceNumber] as extras ([EXTRA_TOKEN], [EXTRA_SEQUENCE_NUMBER]) so the receiver can
 * drop stale or duplicate deliveries.
 */
data class ExactAlarmRequest(
    /** `"sequences"` or `"liminal"`; one pending alarm per namespace. */
    val namespace: String,
    /** Session UUID. */
    val token: String,
    /** `transitionSeq` at scheduling time: the idempotency key. */
    val sequenceNumber: Int,
    val triggerAtElapsed: Long,
    val operationIntent: Intent,
    val showActivityIntent: PendingIntent,
)

interface AlarmScheduler {
    /** True while exact alarms are unavailable and the wake-lock fallback is in use (show a warning). */
    val usingFallback: StateFlow<Boolean>

    /** Replaces any pending alarm in the same namespace. */
    fun schedule(request: ExactAlarmRequest)

    fun cancel(namespace: String)

    /** Call when an alarm reaches its receiver, so [rescheduleAll] never arms it a second time. */
    fun markDelivered(namespace: String, token: String, sequenceNumber: Int)

    /** Re-arms every pending alarm from its monotonic trigger time after a wall-clock or timezone change. */
    fun rescheduleAll()

    companion object {
        const val EXTRA_TOKEN = "dev.zen.scheduling.extra.TOKEN"
        const val EXTRA_SEQUENCE_NUMBER = "dev.zen.scheduling.extra.SEQUENCE_NUMBER"
    }
}
