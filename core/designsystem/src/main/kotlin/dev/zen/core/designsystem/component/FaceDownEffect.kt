package dev.zen.core.designsystem.component

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.zen.core.common.FaceDownShield

/**
 * Samples gravity at 5 Hz while the practice surface is resumed and the screen is on.
 * Unregisters in [DisposableEffect.onDispose], including background and exit.
 */
@Composable
fun FaceDownEffect(active: Boolean, onShielded: (Boolean) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(active, lifecycle) {
        if (!active) {
            onShielded(false)
            return@DisposableEffect onDispose {}
        }
        var resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        var registration: SensorRegistration? = null
        fun sync() {
            val next = if (resumed) SensorRegistration.start(context, onShielded) else null
            if (next == null) registration?.stop()
            registration = next
            if (!resumed) onShielded(false)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    resumed = true
                    sync()
                }

                Lifecycle.Event.ON_STOP -> {
                    resumed = false
                    sync()
                }

                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        sync()
        onDispose {
            lifecycle.removeObserver(observer)
            registration?.stop()
            onShielded(false)
        }
    }
}

private class SensorRegistration(
    private val manager: SensorManager,
    private val listener: SensorEventListener,
) {
    fun stop() {
        manager.unregisterListener(listener)
    }

    companion object {
        fun start(context: Context, onShielded: (Boolean) -> Unit): SensorRegistration? {
            val manager = context.getSystemService(SensorManager::class.java) ?: return null
            val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return null
            var shielded = false
            var condition = false
            var sinceNs = 0L
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val gz = event.values.getOrNull(2) ?: return
                    val inverted = gz < FaceDownShield.INVERT_MPS2
                    val lifted = gz > FaceDownShield.LIFT_MPS2
                    val now = event.timestamp
                    val watching = if (shielded) lifted else inverted
                    if (watching != condition) {
                        condition = watching
                        sinceNs = now
                    }
                    val heldMs = (now - sinceNs) / 1_000_000L
                    val next = FaceDownShield.next(shielded, gz, heldMs)
                    if (next != shielded) {
                        shielded = next
                        condition = false
                        sinceNs = now
                        onShielded(next)
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            val registered = manager.registerListener(listener, sensor, 200_000)
            if (!registered) return null
            return SensorRegistration(manager, listener)
        }
    }
}
