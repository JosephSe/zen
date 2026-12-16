package dev.zen.feature.liminal.session

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.Clock
import dev.zen.core.wrist.AccelSample
import dev.zen.core.wrist.StillnessDetector
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristVerdicts
import dev.zen.feature.liminal.domain.GateDecision
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightstandPassthroughGate
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.RemGate
import kotlinx.coroutines.CoroutineScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes

/** The raw accelerometer, a seam so the gate runs on synthetic traces in tests. */
interface AccelerometerSource {
    fun available(): Boolean = true

    fun registerQuiet(onSample: (AccelSample) -> Unit): Boolean = register(onSample)

    /** Starts delivering samples; `false` when the device has no usable accelerometer. */
    fun register(onSample: (AccelSample) -> Unit): Boolean

    fun unregister()
}

/**
 * Mattress stillness gate (plan 0002 §5). The sensor listens only from the window's
 * `STILLNESS_SAMPLE` boundary (6 min ahead) until its first pulse is due, and is unregistered
 * before the decision is returned. Movement within [LOOKBACK] defers the window by
 * [LiminalTimeline.DEFER_BY]. With no accelerometer, or no readings, the window opens on time.
 */
@Singleton
class MattressAccelerometerGate
@Inject
constructor(
    private val source: AccelerometerSource,
    private val clock: Clock,
) : RemGate {
    private val lock = Any()
    private val detector = StillnessDetector()
    private var listening = false

    val isListening: Boolean get() = synchronized(lock) { listening }

    override fun beginSampling() {
        synchronized(lock) {
            if (listening) return
            detector.reset()
            listening = source.register { sample -> synchronized(lock) { if (listening) detector.add(sample) } }
        }
    }

    override suspend fun evaluateBeforeCue(): GateDecision {
        val moved =
            synchronized(lock) {
                unregisterLocked()
                detector.movedSince(clock.elapsedRealtime() - LOOKBACK.inWholeMilliseconds)
            }
        return if (moved) GateDecision.Defer(LiminalTimeline.DEFER_BY) else GateDecision.FireNow
    }

    override fun stopSampling() {
        synchronized(lock) { unregisterLocked() }
    }

    private fun unregisterLocked() {
        if (!listening) return
        listening = false
        source.unregister()
    }

    companion object {
        val LOOKBACK = 5.minutes
    }
}

/** Picks the gate for a night: its placement, wrapped by the watch when the wrist gate is on. */
fun interface RemGates {
    fun forNight(config: LiminalConfig): RemGate
}

@Singleton
class RemGatesImpl
@Inject
constructor(
    private val mattress: MattressAccelerometerGate,
    link: WristLink,
    verdicts: WristVerdicts,
    clock: Clock,
    @ApplicationScope scope: CoroutineScope,
) : RemGates {
    private val wristOnMattress = PixelWatchRemGate(link, verdicts, clock, scope, fallback = mattress)
    private val wristOnNightstand = PixelWatchRemGate(link, verdicts, clock, scope, fallback = NightstandPassthroughGate)

    override fun forNight(config: LiminalConfig): RemGate = when (config.placementMode) {
        PlacementMode.MATTRESS_PILLOW -> if (config.wristGate) wristOnMattress else mattress
        PlacementMode.NIGHTSTAND -> if (config.wristGate) wristOnNightstand else NightstandPassthroughGate
    }
}

/**
 * `TYPE_ACCELEROMETER` at `SENSOR_DELAY_NORMAL` (about 5 Hz) under a partial wake lock, so readings
 * keep arriving with the screen off. The lock also times out by itself as a backstop.
 */
@Singleton
class AndroidAccelerometerSource
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : AccelerometerSource {
    private val sensorManager: SensorManager? by lazy { context.getSystemService(SensorManager::class.java) }
    private var listener: SensorEventListener? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Synchronized
    override fun register(onSample: (AccelSample) -> Unit): Boolean = register(WAKE_LOCK_TIMEOUT_MS, onSample)

    override fun registerQuiet(onSample: (AccelSample) -> Unit) = register(190_000L, onSample)

    override fun available() = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null

    @Synchronized
    private fun register(watchdog: Long, onSample: (AccelSample) -> Unit): Boolean {
        unregister()
        val manager = sensorManager ?: return false
        val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false
        val callback =
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    // SensorEvent.timestamp shares the elapsedRealtimeNanos time base.
                    onSample(AccelSample(event.timestamp / NANOS_PER_MS, event.values[0], event.values[1], event.values[2]))
                }

                override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
            }
        wakeLock =
            context
                .getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                ?.apply {
                    setReferenceCounted(false)
                    acquire(watchdog)
                }
        if (!runCatching { manager.registerListener(callback, sensor, 200_000) }.getOrDefault(false)) {
            releaseWakeLock()
            return false
        }
        listener = callback
        return true
    }

    @Synchronized
    override fun unregister() {
        listener?.let { sensorManager?.unregisterListener(it) }
        listener = null
        releaseWakeLock()
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
        const val WAKE_LOCK_TAG = "zen:liminal-stillness"

        /** The 6-min lead plus slack; the gate unregisters long before this. */
        val WAKE_LOCK_TIMEOUT_MS = 8.minutes.inWholeMilliseconds
    }
}
