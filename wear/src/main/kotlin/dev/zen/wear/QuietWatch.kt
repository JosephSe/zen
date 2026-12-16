package dev.zen.wear

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.health.services.client.HealthServices
import androidx.health.services.client.MeasureCallback
import androidx.health.services.client.PassiveListenerCallback
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.DeltaDataType
import androidx.health.services.client.data.PassiveListenerConfig
import dev.zen.core.wrist.AccelSample
import dev.zen.core.wrist.HrSample
import dev.zen.core.wrist.PassiveEvidence
import dev.zen.core.wrist.PassiveSettling
import dev.zen.core.wrist.QuietMessage
import dev.zen.core.wrist.QuietMotion
import dev.zen.core.wrist.WristLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs only for a qualified request while the user-armed foreground service is alive. */
internal object QuietWatch {
    private var active: String? = null
    private var job: Job? = null
    private var baseline: Float? = null

    fun stop(id: String? = null) {
        if (id == null || active == id) {
            job?.cancel()
            job = null
            active = null
        }
        if (id == null) baseline = null
    }

    private fun allowed(context: Context) = WristRuntime.armed.value && !WristRuntime.isCharging(context) &&
        WristNightService.heartRateAllowed(context) && WristNightService.backgroundHeartRateAllowed(context)

    /** Called only by the explicit foreground action. The Activity cancels it on pause or ambient. */
    suspend fun measureBaseline(context: Context): Boolean {
        if (!allowed(context) || job != null) return false
        baseline = null
        val start = SystemClock.elapsedRealtime()
        val values = mutableListOf<Float>()
        val measure = HealthServices.getClient(context).measureClient
        val callback = object : MeasureCallback {
            override fun onAvailabilityChanged(dataType: DeltaDataType<*, *>, availability: Availability) = Unit
            override fun onDataReceived(data: DataPointContainer) {
                data.getData(DataType.HEART_RATE_BPM).forEach {
                    if (it.isUsableHeartRate() && it.timeDurationFromBoot.toMillis() in start..start + 60_000 && it.value.isFinite() && it.value > 0) values += it.value.toFloat()
                }
            }
        }
        try {
            measure.registerMeasureCallback(DataType.HEART_RATE_BPM, callback)
            delay(60_000)
        } finally {
            measure.unregisterMeasureCallbackAsync(DataType.HEART_RATE_BPM, callback)
        }
        if (!allowed(context) || values.isEmpty() || job != null) return false
        baseline = values.sorted()[values.size / 2]
        return true
    }

    suspend fun receive(context: Context, node: String, data: ByteArray, link: WristLink) = withContext(Dispatchers.Main.immediate) {
        val request = QuietMessage.request(data, System.currentTimeMillis()) ?: return@withContext
        if (!link.transportAvailable || !allowed(context) || active == request.id) return@withContext
        val prefs = context.getSharedPreferences("return_budget", Context.MODE_PRIVATE)
        val token = request.id.substringBefore(':')
        val revision = request.id.substringAfter(':').toInt()
        val same = prefs.getString("token", null) == token
        val count = if (same) prefs.getInt("count", 0) else 0
        if (count >= 2 || (same && revision <= prefs.getInt("revision", 0))) return@withContext
        if (!prefs.edit().putString("token", token).putInt("revision", revision).putInt("count", count + 1).commit()) return@withContext
        job?.cancel()
        active = request.id
        job = WristRuntime.scope.launch(Dispatchers.Main) {
            try {
                val result = sample(context, request) ?: return@launch
                if (active == request.id && allowed(context)) link.reply(node, QuietMessage.RESULT, result.encode())
            } catch (_: Exception) {
                // Missing permissions, unsupported Health Services or cancellation leave the phone uncertain.
            } finally {
                if (active == request.id) {
                    active = null
                    job = null
                }
            }
        }
    }

    private suspend fun sample(context: Context, request: QuietMessage.Request): QuietMessage.Result? {
        val sensors = context.getSystemService(SensorManager::class.java) ?: return null
        val accel = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return null
        val passive = HealthServices.getClient(context).passiveMonitoringClient
        val start = SystemClock.elapsedRealtime()
        val offset = System.currentTimeMillis() - request.wall
        if (offset !in 0..5000 || !allowed(context)) return null
        val motion = QuietMotion(start, wrist = true)
        val hr = mutableListOf<HrSample>()
        var usable = true
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                motion.add(AccelSample(event.timestamp / 1_000_000, event.values[0], event.values[1], event.values[2]), SystemClock.elapsedRealtime())
            }
        }
        val callback = object : PassiveListenerCallback {
            override fun onPermissionLost() {
                usable = false
            }
            override fun onRegistrationFailed(throwable: Throwable) {
                usable = false
            }
            override fun onNewDataPointsReceived(dataPoints: DataPointContainer) {
                dataPoints.getData(DataType.HEART_RATE_BPM).forEach {
                    val at = it.timeDurationFromBoot.toMillis()
                    if (at in start..SystemClock.elapsedRealtime()) {
                        if (it.isUsableHeartRate()) hr += HrSample(at, it.value.toFloat()) else usable = false
                    }
                }
            }
        }
        val lock = context.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "zen:return-watch") ?: return null
        try {
            lock.acquire(190_000L)
            if (!sensors.registerListener(listener, accel, 200_000)) return null
            passive.setPassiveListenerCallback(
                PassiveListenerConfig.Builder().setDataTypes(setOf(DataType.HEART_RATE_BPM)).build(),
                context.mainExecutor,
                callback,
            )
            // Leave transport time before the phone's reservation expires.
            repeat(33) {
                delay(5000)
                if (!usable || !allowed(context)) return null
            }
            val now = SystemClock.elapsedRealtime()
            val bracket = motion.evaluate(now) ?: return null
            val evidence = PassiveSettling.evaluate(hr, start, now, baseline, usable && allowed(context))
            if (evidence == PassiveEvidence.UNKNOWN) return null
            return QuietMessage.Result(request.id, offset + bracket.start - start, offset + bracket.end - start, bracket.samples, evidence == PassiveEvidence.HR_SETTLING_PRESENT)
        } finally {
            sensors.unregisterListener(listener)
            if (lock.isHeld) lock.release()
            passive.clearPassiveListenerCallbackAsync()
        }
    }
}
