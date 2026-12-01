package dev.zen.core.scheduling

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.edit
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

    /** Namespace → the alarm's receiver and action, so [cancel] still reaches it after a process death. */
    private val armed = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Alarms not yet delivered. It also guards arming and cancelling, so the two never interleave. */
    private val pending = mutableMapOf<String, ExactAlarmRequest>()

    private val _usingFallback = MutableStateFlow(false)
    override val usingFallback: StateFlow<Boolean> = _usingFallback.asStateFlow()

    override fun schedule(request: ExactAlarmRequest) {
        synchronized(pending) {
            pending[request.namespace] = request
            arm(request)
        }
    }

    override fun cancel(namespace: String) {
        synchronized(pending) {
            pending.remove(namespace)
            cancelSystemAlarm(namespace)
            fallback.cancel(namespace)
        }
    }

    override fun markDelivered(namespace: String, token: String, sequenceNumber: Int) {
        synchronized(pending) {
            val request = pending[namespace] ?: return
            if (request.token == token && request.sequenceNumber == sequenceNumber) pending.remove(namespace)
        }
    }

    override fun rescheduleAll() {
        synchronized(pending) { pending.values.toList().forEach(::arm) }
    }

    private fun arm(request: ExactAlarmRequest) {
        if (alarmManager.canScheduleExactAlarms() && armSystemAlarm(request)) {
            _usingFallback.value = false
            fallback.cancel(request.namespace)
        } else {
            cancelSystemAlarm(request.namespace)
            _usingFallback.value = true
            fallback.schedule(request)
        }
    }

    // Lint only recognizes SCHEDULE_EXACT_ALARM; this app holds USE_EXACT_ALARM (plan §6.3, granted at
    // install for alarm/timer apps on API 33+) and the call is guarded by canScheduleExactAlarms().
    @SuppressLint("MissingPermission")
    private fun armSystemAlarm(request: ExactAlarmRequest): Boolean {
        val triggerWall = clock.currentTimeMillis() + (request.triggerAtElapsed - clock.elapsedRealtime())
        val operation =
            operationPendingIntent(
                request.namespace,
                request.operationIntent.withAlarmExtras(request),
                PendingIntent.FLAG_UPDATE_CURRENT,
            )
        return try {
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerWall, request.showActivityIntent), operation)
            remember(request.namespace, request.operationIntent)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm refused; using the wake lock fallback", e)
            false
        }
    }

    /** An operation intent is explicit, so its component and action are all that identify the alarm. */
    private fun remember(namespace: String, operation: Intent) {
        val component = operation.component ?: return
        armed.edit { putString(namespace, listOfNotNull(component.flattenToString(), operation.action).joinToString(SEPARATOR)) }
    }

    private fun cancelSystemAlarm(namespace: String) {
        val stored = armed.getString(namespace, null)?.split(SEPARATOR) ?: return
        val intent = Intent(stored.getOrNull(1)).setComponent(ComponentName.unflattenFromString(stored.first()))
        PendingIntent
            .getBroadcast(context, requestCode(namespace), intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            ?.let { alarmManager.cancel(it) }
        armed.edit { remove(namespace) }
    }

    private fun operationPendingIntent(namespace: String, intent: Intent, flags: Int): PendingIntent = PendingIntent.getBroadcast(context, requestCode(namespace), intent, flags or PendingIntent.FLAG_IMMUTABLE)

    companion object {
        /** Stable per-namespace request code so a new alarm always replaces the previous one. */
        fun requestCode(namespace: String): Int = REQUEST_CODE_BASE + (namespace.hashCode() and 0xFFFF)

        private const val REQUEST_CODE_BASE = 0x5A_0000
        private const val PREFS_NAME = "zen_exact_alarms"
        private const val SEPARATOR = "\n"
        private const val TAG = "ZenAlarms"
    }
}

internal fun Intent.withAlarmExtras(request: ExactAlarmRequest): Intent = Intent(this)
    .putExtra(AlarmScheduler.EXTRA_TOKEN, request.token)
    .putExtra(AlarmScheduler.EXTRA_SEQUENCE_NUMBER, request.sequenceNumber)
