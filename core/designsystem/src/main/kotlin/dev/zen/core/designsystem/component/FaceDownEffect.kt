package dev.zen.core.designsystem.component

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.zen.core.common.FaceDownTracker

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
        var screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive != false
        var registration: SensorRegistration? = null
        fun sync() {
            val listen = resumed && screenOn
            val next = if (listen) SensorRegistration.start(context, onShielded) else null
            if (next == null) registration?.stop()
            registration = next
            if (!listen) onShielded(false)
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
        val screen = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                screenOn = intent.action != Intent.ACTION_SCREEN_OFF
                sync()
            }
        }
        lifecycle.addObserver(observer)
        context.registerReceiver(
            screen,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            Context.RECEIVER_NOT_EXPORTED,
        )
        sync()
        onDispose {
            lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(screen) }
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
            val sensor = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                ?: return null
            val tracker = FaceDownTracker()
            var announced = false
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val gz = event.values.getOrNull(2) ?: return
                    val atMs = event.timestamp / 1_000_000L
                    val next = tracker.sample(gz, atMs)
                    if (next != announced) {
                        announced = next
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
