package dev.zen.core.scheduling

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fallback used only when `canScheduleExactAlarms()` is false (plan §6.1): holds a bounded partial
 * wake lock and delays on the application scope while the session's foreground service keeps the
 * process alive, then delivers the same broadcast an exact alarm would.
 */
@Singleton
class WakeLockScheduler
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val powerManager: PowerManager = context.getSystemService(PowerManager::class.java)
    private val jobs = mutableMapOf<String, Job>()

    fun schedule(request: ExactAlarmRequest) {
        synchronized(jobs) {
            jobs.remove(request.namespace)?.cancel()
            jobs[request.namespace] =
                scope.launch {
                    val delayMs = (request.triggerAtElapsed - clock.elapsedRealtime()).coerceAtLeast(0L)
                    val wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                    wakeLock.setReferenceCounted(false)
                    wakeLock.acquire(delayMs + WAKE_LOCK_SLACK_MS)
                    var delivered = false
                    try {
                        delay(delayMs)
                        deliver(request, wakeLock)
                        delivered = true
                    } finally {
                        // Once sent, the lock belongs to the delivery.
                        if (!delivered) wakeLock.releaseIfHeld()
                    }
                }
        }
    }

    /** Ordered, so the wake lock is released only after the receiver has finished, `goAsync` work included. */
    private fun deliver(request: ExactAlarmRequest, wakeLock: PowerManager.WakeLock) {
        val intent =
            request.operationIntent
                .withAlarmExtras(request)
                .setPackage(context.packageName)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        val whenDone =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = wakeLock.releaseIfHeld()
            }
        context.sendOrderedBroadcast(intent, null, whenDone, null, Activity.RESULT_OK, null, null)
    }

    private fun PowerManager.WakeLock.releaseIfHeld() {
        if (isHeld) release()
    }

    fun cancel(namespace: String) {
        synchronized(jobs) { jobs.remove(namespace)?.cancel() }
    }

    private companion object {
        const val WAKE_LOCK_TAG = "zen:alarm-fallback"
        const val WAKE_LOCK_SLACK_MS = 10_000L
    }
}
