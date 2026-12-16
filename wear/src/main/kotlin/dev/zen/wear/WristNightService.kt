package dev.zen.wear

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.health.services.client.HealthServices
import androidx.health.services.client.MeasureCallback
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.DeltaDataType
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import dev.zen.core.wrist.AccelSample
import dev.zen.core.wrist.HrSample
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristSamplingSession
import dev.zen.core.wrist.WristVerdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The watch's REM gate (plan 0003 §5.1). Armed from the watch screen at bedtime, it stays in the
 * foreground all night doing nothing until the phone asks; each `query_state` then samples heart
 * rate (Health Services) and wrist motion for up to [SAMPLE_CAP_MS] under a short wake lock,
 * sending a verdict every minute once 3 minutes are in. Unarmed, a request still tries to start it
 * for one run; if Android refuses a background start, the phone hears `UNKNOWN` and decides alone.
 */
class WristNightService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sampling: Sampling? = null
    private var disarmJob: Job? = null
    private var armed = false
    private val arming by lazy { WristArming(this) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null && arming.remainingMs() <= 0L) {
            disarm()
            return START_NOT_STICKY
        }
        if (!enterForeground()) {
            if (intent?.action == ACTION_SAMPLE) reply(WristVerdict.UNKNOWN)
            if (intent?.action == ACTION_DISARM) disarm() else stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_ARM -> arm(ARMED_MAX_MS)

            ACTION_DISARM -> disarm()

            ACTION_SAMPLE -> {
                // A reclaimed watch has forgotten it was armed: the deadline on disk says so.
                if (!armed) rearmFromDisk()
                startSampling()
            }

            ACTION_STOP_SAMPLING -> stopSampling()

            // Android bringing the service back after it reclaimed the process (a null intent), or the watch app asking.
            else -> restoreArming()
        }
        // Armed means "ask Android to bring this back": a RAM-only flag would silently disarm the night.
        return if (armed) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        QuietWatch.stop()
        sampling?.stop()
        sampling = null
        WristRuntime.setArmed(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun arm(durationMs: Long) {
        arming.armFor(durationMs)
        keepArmed(durationMs)
    }

    private fun keepArmed(durationMs: Long) {
        armed = true
        WristRuntime.setArmed(true)
        disarmJob?.cancel()
        // delay() counts only time awake, which stops while the watch sleeps; elapsedRealtime() and the
        // deadline on disk do not. So the deadline is checked every minute the watch is awake.
        disarmJob = scope.launch {
            var left = durationMs
            while (left > 0L) {
                delay(left.coerceAtMost(DEADLINE_CHECK_MS))
                left = arming.remainingMs()
            }
            disarm()
        }
    }

    /** Picks arming up again from the deadline on disk. `false` when none is left. */
    private fun rearmFromDisk(): Boolean {
        val remaining = arming.remainingMs()
        if (remaining <= 0L) return false
        keepArmed(remaining)
        return true
    }

    /** A restart with nothing left to keep running has no reason to stay. */
    private fun restoreArming() {
        if (!rearmFromDisk()) disarm()
    }

    private fun disarm() {
        QuietWatch.stop()
        armed = false
        arming.clear()
        disarmJob?.cancel()
        sampling?.stop()
        sampling = null
        WristRuntime.setArmed(false)
        stopSelf()
    }

    private fun startSampling() {
        if (sampling != null) return
        if (WristRuntime.isCharging(this)) {
            // On the charger the wrist tells nothing; let the phone decide.
            reply(WristVerdict.UNKNOWN)
            if (!armed) stopSelf()
            return
        }
        sampling = Sampling(this).also { it.start() }
        scope.launch {
            val run = sampling ?: return@launch
            if (!backgroundHeartRateAllowed(this@WristNightService)) {
                delay(FOREGROUND_HR_MAX_MS)
                if (sampling === run) {
                    run.stopHeartRateOnly()
                }
                delay((WristProtocolTiming.FIRST_VERDICT_MS - FOREGROUND_HR_MAX_MS).coerceAtLeast(0L))
            } else {
                delay(WristProtocolTiming.FIRST_VERDICT_MS)
            }
            while (sampling === run) {
                reply(run.verdict())
                if (SystemClock.elapsedRealtime() - run.session.startedElapsed >= SAMPLE_CAP_MS) break
                delay(WristProtocolTiming.VERDICT_EVERY_MS)
            }
            if (sampling === run) stopSampling()
        }
    }

    private fun stopSampling() {
        sampling?.stop()
        sampling = null
        if (!armed) stopSelf()
    }

    private fun reply(verdict: WristVerdict) {
        val link = WristRuntime.link(this)
        WristRuntime.scope.launch { link.send(WristProtocol.VERDICT, WristProtocol.encode(verdict)) }
    }

    /**
     * Android crashes the app unless `startForeground` follows every `startForegroundService`, even
     * for a service about to stop. So a refused `health` start (no heart-rate permission) still goes
     * foreground, as a short service. `false` when only that fallback was possible.
     */
    private fun enterForeground(): Boolean {
        getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(NotificationChannel(CHANNEL_ID, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW))
        val builder =
            NotificationCompat
                .Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notification_armed))
                .setOngoing(true)
                .setSilent(true)
        // An Ongoing Activity keeps a way back to the screen on the watch face, so the night screen is a tap away at 4 AM.
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, WristActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        OngoingActivity
            .Builder(applicationContext, NOTIFICATION_ID, builder)
            .setStaticIcon(android.R.drawable.ic_menu_compass)
            .setTouchIntent(open)
            .setStatus(Status.Builder().addTemplate(getString(R.string.notification_armed)).build())
            .build()
            .apply(applicationContext)
        val notification: Notification = builder.build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Wrist gate cannot run in the foreground", e)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                try {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
                } catch (fallbackFailure: IllegalStateException) {
                    Log.w(TAG, "Short foreground fallback refused", fallbackFailure)
                }
            }
            false
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Background foreground-service start refused", e)
            false
        }
    }

    /** One sampling run: accelerometer + heart rate into a [WristSamplingSession]. */
    private class Sampling(
        private val context: Context,
    ) : SensorEventListener {
        val session = WristSamplingSession(SystemClock.elapsedRealtime())
        private val sensors = context.getSystemService(SensorManager::class.java)
        private val measure = HealthServices.getClient(context).measureClient
        private var wakeLock: PowerManager.WakeLock? = null
        private var heartRateOn = false

        private val heartRate =
            object : MeasureCallback {
                override fun onAvailabilityChanged(dataType: DeltaDataType<*, *>, availability: Availability) = Unit

                override fun onDataReceived(data: DataPointContainer) {
                    data.getData(DataType.HEART_RATE_BPM).filter { it.isUsableHeartRate() }.forEach { point ->
                        session.addHeartRate(HrSample(point.timeDurationFromBoot.toMillis(), point.value.toFloat()))
                    }
                }
            }

        fun start() {
            wakeLock =
                context
                    .getSystemService(PowerManager::class.java)
                    ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                    ?.apply {
                        setReferenceCounted(false)
                        acquire(SAMPLE_CAP_MS + WAKE_LOCK_SLACK_MS)
                    }
            sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
            if (heartRateAllowed(context)) {
                measure.registerMeasureCallback(DataType.HEART_RATE_BPM, heartRate)
                heartRateOn = true
            }
        }

        fun verdict(): WristVerdict {
            val nowElapsed = SystemClock.elapsedRealtime()
            if (!backgroundHeartRateAllowed(context) && nowElapsed - session.startedElapsed > FOREGROUND_HR_MAX_MS) {
                return WristVerdict.UNKNOWN
            }
            return session.verdict(nowElapsed, WristRuntime.isCharging(context))
        }

        fun stopHeartRateOnly() {
            if (heartRateOn) {
                heartRateOn = false
                measure.unregisterMeasureCallbackAsync(DataType.HEART_RATE_BPM, heartRate)
            }
        }

        fun stop() {
            sensors?.unregisterListener(this)
            stopHeartRateOnly()
            wakeLock?.takeIf { it.isHeld }?.release()
            wakeLock = null
        }

        override fun onSensorChanged(event: SensorEvent) {
            session.addMotion(AccelSample(event.timestamp / NANOS_PER_MS, event.values[0], event.values[1], event.values[2]))
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    companion object {
        private const val TAG = "ZenWristGate"
        private const val CHANNEL_ID = "wrist_gate"
        internal const val NOTIFICATION_ID = 0x2157
        private const val WAKE_LOCK_TAG = "zen:wrist-gate"
        private const val NANOS_PER_MS = 1_000_000L

        /** The phone starts 6 min ahead of the window; 8 min covers a late decision. */
        const val SAMPLE_CAP_MS = 8 * 60_000L
        private const val WAKE_LOCK_SLACK_MS = 60_000L

        /** Arming lasts one night at most. */
        internal const val ARMED_MAX_MS = 12 * 60 * 60_000L

        /** How often, in time awake, the arming deadline is checked against the wall clock. */
        private const val DEADLINE_CHECK_MS = 60_000L

        const val ACTION_ARM = "dev.zen.wear.action.ARM"
        const val ACTION_DISARM = "dev.zen.wear.action.DISARM"
        const val ACTION_SAMPLE = "dev.zen.wear.action.SAMPLE"
        const val ACTION_STOP_SAMPLING = "dev.zen.wear.action.STOP_SAMPLING"
        const val ACTION_RESTORE = "dev.zen.wear.action.RESTORE"

        /** Foreground-only watch HR sampling cap when background HR permission is missing (plan 0004 §5). */
        const val FOREGROUND_HR_MAX_MS = 60_000L

        /** The runtime heart-rate permission for this Wear OS version. */
        val heartRatePermission: String
            get() = if (Build.VERSION.SDK_INT >= BAKLAVA) HEALTH_READ_HEART_RATE else Manifest.permission.BODY_SENSORS

        /** The runtime background heart-rate permission for this Wear OS version. */
        val backgroundHeartRatePermission: String
            get() = if (Build.VERSION.SDK_INT >= BAKLAVA) HEALTH_READ_HEART_RATE_IN_BACKGROUND else Manifest.permission.BODY_SENSORS_BACKGROUND

        fun heartRateAllowed(context: Context): Boolean = context.checkSelfPermission(heartRatePermission) == PackageManager.PERMISSION_GRANTED

        fun backgroundHeartRateAllowed(context: Context): Boolean = context.checkSelfPermission(backgroundHeartRatePermission) == PackageManager.PERMISSION_GRANTED

        /** Wear OS 4+ (Android 13) hides the notification, and so the Ongoing Activity, until the user allows it. */
        fun notificationsAllowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        /** Android 14+ refuses the `health` foreground type without the heart-rate permission. */
        private fun mayRunInForeground(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || heartRateAllowed(context)

        /** From the watch screen (foreground), so only a missing permission stops the arming. */
        fun arm(context: Context, on: Boolean) {
            if (on && !mayRunInForeground(context)) return
            context.startForegroundService(Intent(context, WristNightService::class.java).setAction(if (on) ACTION_ARM else ACTION_DISARM))
        }

        /**
         * From the watch screen (foreground): brings the service back when Android reclaimed the watch
         * process while the arming on disk is still running.
         */
        fun restoreIfArmed(context: Context) {
            if (WristRuntime.armed.value || WristArming(context).remainingMs() <= 0L || !mayRunInForeground(context)) return
            context.startForegroundService(Intent(context, WristNightService::class.java).setAction(ACTION_RESTORE))
        }

        /** From a phone message (background): may be refused when the gate is not armed. */
        fun sample(context: Context, link: WristLink = WristRuntime.link(context)) {
            if (!mayRunInForeground(context)) {
                Log.w(TAG, "No heart-rate permission; the phone decides")
                answerUnknown(link)
                return
            }
            try {
                context.startForegroundService(Intent(context, WristNightService::class.java).setAction(ACTION_SAMPLE))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Wrist gate not armed; the phone decides", e)
                answerUnknown(link)
            }
        }

        private fun answerUnknown(link: WristLink) {
            WristRuntime.scope.launch { link.send(WristProtocol.VERDICT, WristProtocol.encode(WristVerdict.UNKNOWN)) }
        }

        fun stopSampling(context: Context) {
            try {
                context.startService(Intent(context, WristNightService::class.java).setAction(ACTION_STOP_SAMPLING))
            } catch (e: IllegalStateException) {
                // Not running: nothing to stop.
                Log.d(TAG, "Wrist gate already idle", e)
            }
        }

        private const val BAKLAVA = 36
        private const val HEALTH_READ_HEART_RATE = "android.permission.health.READ_HEART_RATE"
        private const val HEALTH_READ_HEART_RATE_IN_BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    }
}

/** When verdicts go out after a `query_state`. */
object WristProtocolTiming {
    /** A full heart-rate window first. */
    const val FIRST_VERDICT_MS = 3 * 60_000L
    const val VERDICT_EVERY_MS = 60_000L
}
