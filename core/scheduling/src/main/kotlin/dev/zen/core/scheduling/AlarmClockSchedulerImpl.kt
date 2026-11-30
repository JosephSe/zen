package dev.zen.core.scheduling

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.common.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `AlarmManager.setAlarmClock` scheduler (plan §6.1): the only alarm type that fires exactly in
 * Doze. Monotonic `triggerAtElapsed` is converted to wall time at scheduling time and re-converted
 * by [rescheduleAll] when the wall clock shifts. Falls back to [WakeLockScheduler] only when exact
 * alarms are not permitted.
 */
@Singleton
class AlarmClockSchedulerImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: Clock,
    private val fallback: WakeLockScheduler,
) : AlarmScheduler {
    private val alarmManager: AlarmManager = context.getSystemService(AlarmManager::class.java)
    private val pending = mutableMapOf<String, ExactAlarmRequest>()

    private val _usingFallback = MutableStateFlow(false)
    override val usingFallback: StateFlow<Boolean> = _usingFallback.asStateFlow()

    override fun schedule(request: ExactAlarmRequest) {
        synchronized(pending) { pending[request.namespace] = request }
        arm(request)
    }

    override fun cancel(namespace: String) {
        // Matching needs the same explicit component; a stale alarm surviving process death is
        // dropped by the receiver's token/sequence check instead.
        val removed = synchronized(pending) { pending.remove(namespace) }
        if (removed != null) {
            alarmManager.cancel(operationPendingIntent(namespace, removed.operationIntent, PendingIntent.FLAG_UPDATE_CURRENT))
        }
        fallback.cancel(namespace)
    }

    override fun rescheduleAll() {
        val requests = synchronized(pending) { pending.values.toList() }
        requests.forEach(::arm)
    }

    // Lint only recognizes SCHEDULE_EXACT_ALARM; this app holds USE_EXACT_ALARM (plan §6.3, granted at
    // install for alarm/timer apps on API 33+) and the call is guarded by canScheduleExactAlarms().
    @SuppressLint("MissingPermission")
    private fun arm(request: ExactAlarmRequest) {
        if (alarmManager.canScheduleExactAlarms()) {
            _usingFallback.value = false
            fallback.cancel(request.namespace)
            val triggerWall = clock.currentTimeMillis() + (request.triggerAtElapsed - clock.elapsedRealtime())
            val operation =
                operationPendingIntent(
                    request.namespace,
                    request.operationIntent.withAlarmExtras(request),
                    PendingIntent.FLAG_UPDATE_CURRENT,
                )
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerWall, request.showActivityIntent), operation)
        } else {
            _usingFallback.value = true
            fallback.schedule(request)
        }
    }

    private fun operationPendingIntent(namespace: String, intent: Intent, flags: Int): PendingIntent = PendingIntent.getBroadcast(context, requestCode(namespace), intent, flags or PendingIntent.FLAG_IMMUTABLE)

    companion object {
        /** Stable per-namespace request code so a new alarm always replaces the previous one. */
        fun requestCode(namespace: String): Int = REQUEST_CODE_BASE + (namespace.hashCode() and 0xFFFF)

        private const val REQUEST_CODE_BASE = 0x5A_0000
    }
}

internal fun Intent.withAlarmExtras(request: ExactAlarmRequest): Intent = Intent(this)
    .putExtra(AlarmScheduler.EXTRA_TOKEN, request.token)
    .putExtra(AlarmScheduler.EXTRA_SEQUENCE_NUMBER, request.sequenceNumber)
