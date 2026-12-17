package dev.zen.feature.sequences.session

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import dev.zen.core.audio.BellPlayer
import dev.zen.core.audio.GroundInterference
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.feature.sequences.domain.GroundKeyRecognizer
import dev.zen.feature.sequences.domain.GroundProfile
import dev.zen.feature.sequences.domain.GroundSample
import dev.zen.feature.sequences.domain.SessionTimeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal fun Context.groundDebug() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

internal fun Context.groundRoute(): String {
    val audio = requireNotNull(getSystemService(AudioManager::class.java))
    return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.id }.sorted().joinToString() + "/" +
        audio.getStreamVolume(AudioManager.STREAM_MUSIC) + "/" + audio.getStreamVolume(AudioManager.STREAM_ALARM)
}

private fun Context.unplugged() = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) == 0

/** Main-thread callbacks. Stop rather than replay queued commands when coverage is poor. */
internal suspend fun Context.groundWindow(duration: Long, route: String, accept: suspend (GroundSample) -> Unit) {
    require(groundDebug() && unplugged() && duration in 1..3600000L)
    val audio = requireNotNull(getSystemService(AudioManager::class.java))
    val sensors = requireNotNull(getSystemService(SensorManager::class.java))
    val sensor = requireNotNull(sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER))
    val queue = Channel<GroundSample>(32)
    val listener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(event: SensorEvent) {
            val g = SensorManager.GRAVITY_EARTH.toDouble()
            val p = GroundSample(event.timestamp / 1000000, event.values[0] / g, event.values[1] / g, event.values[2] / g)
            if (queue.trySend(p).isFailure) queue.close()
        }
    }
    val lock = if (sensor.isWakeUpSensor) null else getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Zen:GroundKey")
    val start = SystemClock.elapsedRealtime()
    var checkAt = start
    var previous: Long? = null
    var first = 0L
    var count = 0L
    try {
        check(sensors.registerListener(listener, sensor, 10000, 0))
        lock?.acquire(duration)
        while (true) {
            val left = start + duration - SystemClock.elapsedRealtime()
            if (left <= 0) break
            val wait = if (previous == null) 500L else 100L
            val sample = withTimeoutOrNull(minOf(left, wait)) { queue.receive() }
            if (sample == null) {
                check(left <= wait)
                break
            }
            val now = SystemClock.elapsedRealtime()
            if (now >= start + duration) break
            check(now - sample.ms in -1..100)
            previous?.let { check(sample.ms - it in 1..100) } ?: run { first = sample.ms }
            previous = sample.ms
            if (now >= checkAt) {
                check(unplugged() && route == groundRoute() && audio.mode == AudioManager.MODE_NORMAL)
                check(count * 1000 >= (sample.ms - first) * 80)
                checkAt = now + 500
            }
            count++
            accept(sample)
        }
    } finally {
        sensors.unregisterListener(listener)
        queue.cancel()
        if (lock?.isHeld == true) lock.release()
    }
}

private data class Listening(val token: String, val transition: Int, val deadline: Long, val profile: GroundProfile, val route: String, val paused: Boolean)

internal suspend fun monitorGround(context: Context, controller: SessionController, bell: BellPlayer, coordinator: ActivePracticeCoordinator) {
    combine(controller.session, coordinator.activePractice) { active, owner ->
        // A Liminal night can never use the sit sensor, including during cold restore.
        if (owner != ActivePracticeType.SEQUENCE) return@combine null
        val rt = active?.runtime
        val g = rt?.ground
        val since = g?.listeningSince
        if (active == null || rt == null || g == null || since == null) {
            null
        } else {
            Listening(active.token, rt.transitionSeq, since + g.remaining(since), g.arm.profile, g.arm.route, rt.isPaused)
        }
    }.distinctUntilChanged().collectLatest { key ->
        if (key == null) return@collectLatest
        // A successful commit changes the listening key and cancels collectLatest.
        // Finish the snapshot and its acknowledgement even when this listener is replaced.
        suspend fun deliver(at: Long, event: GroundEvent) = withContext(NonCancellable) {
            controller.groundEvent(key.token, key.transition, at, event)
        }
        var failed = false
        try {
            val detector = GroundKeyRecognizer(key.profile.threshold, key.profile)
            var quiet: Long? = null
            var acquired = false
            var attempt: Long? = null
            val left = key.deadline - SystemClock.elapsedRealtime()
            if (left > 0) {
                context.groundWindow(left, key.route) { p ->
                    val due = controller.session.value?.runtime?.let(SessionTimeline::nextBoundary)?.atElapsed
                    if (bell.isPlaying.value || GroundInterference.masked(p.ms) || (due != null && p.ms >= due - 50)) {
                        detector.mask(p.ms + key.profile.ringingMs)
                        quiet = null
                        attempt = null
                    } else {
                        val pair = detector.push(p)
                        check(!detector.suspended)
                        if (!acquired) {
                            val begin = attempt ?: p.ms.also { attempt = it }
                            check(p.ms - begin < 8000)
                            if (detector.level >= key.profile.threshold) {
                                quiet = null
                            } else if (p.ms - (quiet ?: p.ms.also { quiet = it }) >= 2000) {
                                acquired = true
                            }
                        } else if (pair != null) {
                            check(context.unplugged() && context.groundRoute() == key.route && context.getSystemService(AudioManager::class.java)?.mode == AudioManager.MODE_NORMAL)
                            deliver(p.ms, GroundEvent.PAIR)
                        }
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        }
        deliver(SystemClock.elapsedRealtime(), if (failed) GroundEvent.SUSPEND else GroundEvent.EXPIRE)
    }
}
