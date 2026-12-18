package dev.zen.feature.liminal.ui.bedside

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.zen.core.common.AcousticHorizon
import dev.zen.core.common.BedTurnCheck
import dev.zen.core.wrist.AccelSample
import dev.zen.core.wrist.StillnessDetector
import dev.zen.feature.liminal.data.MicrophoneLease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import dev.zen.core.common.BuildConfig as Trials

private val bedTurnBusy = AtomicBoolean(false)

// Runs independently of the sensor callback, including when no first sample arrives.
internal suspend fun awaitBedStall(now: () -> Long, last: () -> Long) {
    while (true) {
        val remaining = 1_000L - (now() - last())
        if (remaining <= 0L) return
        delay(remaining)
    }
}

@Composable
fun BedTurnPanel(
    onNightstand: () -> Unit,
    onMattress: () -> Unit,
    onPing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("Ready") }
    var verdict by remember { mutableStateOf<String?>(null) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) running = false
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            running = false
        }
    }
    DisposableEffect(running) {
        if (!running) return@DisposableEffect onDispose { }
        if (!bedTurnBusy.compareAndSet(false, true)) {
            verdict = "Check unavailable"
            running = false
            return@DisposableEffect onDispose { }
        }
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (manager == null || sensor == null) {
            verdict = "Check unavailable"
            running = false
            bedTurnBusy.set(false)
            return@DisposableEffect onDispose { }
        }
        val samples = ArrayList<Pair<Long, Float>>()
        val detector = StillnessDetector()
        var origin = 0L
        var lastSample = 0L
        var lastArrival = android.os.SystemClock.elapsedRealtime()
        var watchdog: Job? = null
        var pinged = false
        var stopped = false
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                if (stopped || !running) return
                lastArrival = android.os.SystemClock.elapsedRealtime()
                val at = event.timestamp / 1_000_000L
                if (origin == 0L) origin = at
                val t = at - origin
                if (lastSample != 0L && at - lastSample >= 1_000L) {
                    finish(manager, this, "Check unavailable")
                    return
                }
                lastSample = at
                val delta = detector.add(AccelSample(t, event.values[0], event.values[1], event.values[2]))
                samples += t to delta
                phase = BedTurnCheck.guidance(t)
                if (!pinged && t >= BedTurnCheck.PING) {
                    pinged = true
                    onPing()
                }
                if (t >= BedTurnCheck.TOTAL_MS) {
                    val result = BedTurnCheck.evaluate(samples, StillnessDetector.DEFAULT_THRESHOLD_MS2)
                    finish(
                        manager,
                        this,
                        when (result) {
                            BedTurnCheck.Verdict.MOVEMENT_REGISTERED -> "Movement registered"
                            BedTurnCheck.Verdict.MOVEMENT_WHILE_STILL -> "Movement while still"
                            BedTurnCheck.Verdict.NO_TURN -> "No turn detected"
                            BedTurnCheck.Verdict.UNAVAILABLE -> "Check unavailable"
                        },
                    )
                    if (result != BedTurnCheck.Verdict.UNAVAILABLE) onPing()
                }
            }

            fun finish(manager: SensorManager, listener: SensorEventListener, text: String) {
                if (stopped) return
                stopped = true
                watchdog?.cancel()
                manager.unregisterListener(listener)
                verdict = text
                running = false
            }
        }
        val ok = manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        if (ok) {
            watchdog = scope.launch {
                awaitBedStall(android.os.SystemClock::elapsedRealtime) { lastArrival }
                listener.finish(manager, listener, "Check unavailable")
            }
        } else {
            verdict = "Check unavailable"
            running = false
            bedTurnBusy.set(false)
        }
        onDispose {
            stopped = true
            watchdog?.cancel()
            manager.unregisterListener(listener)
            bedTurnBusy.set(false)
        }
    }
    Column(modifier.fillMaxWidth().testTag("bed_turn_panel"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Bed turn", style = MaterialTheme.typography.titleMedium)
        Text(verdict ?: phase, color = Color(0xFFE05A00), modifier = Modifier.testTag("bed_turn_phase"))
        Text("A partner or pet can move the mattress. This does not change the arm gate.")
        TextButton(onNightstand, Modifier.testTag("bed_turn_nightstand")) { Text("Switch to nightstand") }
        TextButton(onMattress, Modifier.testTag("bed_turn_mattress")) { Text("Switch to mattress") }
        TextButton({
            verdict = null
            phase = BedTurnCheck.guidance(0)
            running = true
        }, enabled = !running, modifier = Modifier.testTag("bed_turn_start")) {
            Text(if (running) "Listening to the bed" else "Start 20 second check")
        }
    }
}

@Composable
fun AcousticHorizonPanel(
    calibratedDb: Double?,
    lowHz: Double,
    highHz: Double,
    trimChoices: List<Pair<Int, String>>,
    onSave: (Double) -> Unit,
    onTrim: (Int) -> Unit,
    onArmUnchanged: () -> Unit,
    onRecalibrate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var reading by remember { mutableStateOf<AcousticHorizon.RoomReading?>(null) }
    var latest by remember { mutableStateOf<Double?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, job) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) job?.cancel()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            job?.cancel()
        }
    }
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    Column(modifier.fillMaxWidth().testTag("acoustic_horizon_panel"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Room", style = MaterialTheme.typography.titleMedium)
        if (!granted) {
            Text("Microphone is off. Zen does not ask for it here. Voice Recall is the grant.")
            return@Column
        }
        Text("Floor Finder stores the room. Check room listens for 2 seconds and keeps nothing.")
        val current = reading
        if (current != null) {
            Text(roomCopy(current), Modifier.testTag("acoustic_horizon_message"))
        }
        TextButton({
            job?.cancel()
            job = scope.launch {
                val level = measureRoom(context, lowHz, highHz)
                latest = level
                reading = AcousticHorizon.reading(level, calibratedDb)
            }
        }, Modifier.testTag("acoustic_horizon_check")) { Text("Check room") }
        val measured = latest
        if (current is AcousticHorizon.RoomReading.NeedsBaseline && measured != null) {
            TextButton({ onSave(measured) }, Modifier.testTag("acoustic_horizon_save")) { Text("Save this room") }
        }
        if (current is AcousticHorizon.RoomReading.Compared && current.advice == AcousticHorizon.Advice.MASKED) {
            TextButton(onRecalibrate, Modifier.testTag("acoustic_horizon_recalibrate")) { Text("Recalibrate") }
            TextButton(onArmUnchanged, Modifier.testTag("acoustic_horizon_arm_unchanged")) { Text("Arm unchanged") }
        }
        if (current is AcousticHorizon.RoomReading.Compared && current.advice == AcousticHorizon.Advice.STARTLE) {
            trimChoices.forEach { (db, label) ->
                TextButton({ onTrim(db) }, Modifier.testTag("acoustic_horizon_trim_${-db}")) { Text(label) }
            }
            if (trimChoices.isEmpty()) {
                Text("This calibration is already at the quiet limit.")
            }
        }
    }
}

private fun roomCopy(reading: AcousticHorizon.RoomReading): String = when (reading) {
    AcousticHorizon.RoomReading.Unavailable -> "Check unavailable"

    is AcousticHorizon.RoomReading.NeedsBaseline -> "Room measured. Floor Finder stores the next baseline."

    is AcousticHorizon.RoomReading.Compared -> when (reading.advice) {
        AcousticHorizon.Advice.MASKED -> "Room is louder than calibration (${formatDelta(reading.deltaDb)} dB). The chime may be masked."
        AcousticHorizon.Advice.STARTLE -> "Room is much quieter than calibration (${formatDelta(reading.deltaDb)} dB)."
        AcousticHorizon.Advice.UNCHANGED -> "Room is close to calibration (${formatDelta(reading.deltaDb)} dB)."
    }
}

private fun formatDelta(delta: Double): String = "%+.0f".format(delta)

internal suspend fun measureRoom(context: Context, lowHz: Double, highHz: Double): Double? = withContext(Dispatchers.IO) {
    if (!Trials.HORIZON || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        return@withContext null
    }
    if (!MicrophoneLease.tryAcquire()) return@withContext null
    val rate = 16_000
    val pcm = ShortArray(rate * 2)
    var record: AudioRecord? = null
    try {
        if (!coroutineContext.isActive) return@withContext null
        val size = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (size <= 0) return@withContext null
        record = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size * 2)
        if (record.state != AudioRecord.STATE_INITIALIZED) return@withContext null
        record.startRecording()
        var read = 0
        while (read < pcm.size && coroutineContext.isActive) {
            val n = record.read(pcm, read, pcm.size - read)
            if (n <= 0) break
            read += n
        }
        if (!coroutineContext.isActive || read < rate) return@withContext null
        val slice = pcm.copyOf(read)
        val level = AcousticHorizon.bandRmsDbfs(slice, rate, lowHz, highHz)
        AcousticHorizon.wipe(slice)
        level
    } catch (_: SecurityException) {
        null
    } finally {
        runCatching { record?.stop() }
        record?.release()
        AcousticHorizon.wipe(pcm)
        MicrophoneLease.release()
    }
}
