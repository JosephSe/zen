package dev.zen.feature.sequences.ui.start

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.SystemClock
import dev.zen.core.audio.ZenVibration
import dev.zen.core.common.RhythmPoint
import dev.zen.feature.sequences.domain.ArrivalObservation
import dev.zen.feature.sequences.domain.ArrivalQualityGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Runs on Main with the dialog. All buffers are scoped to this single foreground observation. */
internal suspend fun observeRhythm(context: Context): ArrivalObservation? {
    val sensors = context.getSystemService(SensorManager::class.java) ?: return null
    val accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return null
    fun pluggedIn() = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) != 0
    if (pluggedIn()) return null
    val points = ArrayList<RhythmPoint>(2250)
    val invalid = mutableListOf<Long>()
    val start = SystemClock.elapsedRealtime()
    val abort = CompletableDeferred<Unit>()
    var gross = 0
    val listener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(event: SensorEvent) {
            val ms = event.timestamp / 1_000_000
            if (ms !in start..start + 90_000L || abort.isCompleted) return
            if (points.size >= 12_000 || (points.size % 25 == 0 && pluggedIn())) {
                abort.complete(Unit)
                return
            }
            val g = SensorManager.GRAVITY_EARTH.toDouble()
            val p = RhythmPoint(ms, event.values[0] / g, event.values[1] / g, event.values[2] / g)
            points.add(p)
            if (ZenVibration.activeAt(ms)) invalid.add(ms)
            gross = if (abs(p.length - 1) > 0.10) gross + 1 else 0
            if (gross >= 125) abort.complete(Unit)
        }
    }
    try {
        if (!sensors.registerListener(listener, accelerometer, 40_000, 0)) return null
        if (withTimeoutOrNull(90_000L) { abort.await() } != null) return null
    } catch (_: SecurityException) {
        return null
    } finally {
        sensors.unregisterListener(listener)
    }
    val first = points.firstOrNull() ?: return null
    if (first.ms - start > 200 || start + 90_000L - points.last().ms > 200 || pluggedIn()) return null
    val data = points.toList()
    val interruptions = invalid.toList()
    val now = System.currentTimeMillis()
    return withContext(Dispatchers.Default) { ArrivalQualityGate.observed(data, interruptions, now) }
}
