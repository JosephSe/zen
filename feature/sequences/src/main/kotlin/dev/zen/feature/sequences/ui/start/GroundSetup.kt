package dev.zen.feature.sequences.ui.start

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.zen.core.audio.GroundInterference
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.database.dao.SequenceDao
import dev.zen.core.database.entity.GroundKeyProfile
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.feature.sequences.domain.GroundArm
import dev.zen.feature.sequences.domain.GroundCalibration
import dev.zen.feature.sequences.domain.GroundKeyRecognizer
import dev.zen.feature.sequences.domain.GroundMode
import dev.zen.feature.sequences.domain.GroundProfile
import dev.zen.feature.sequences.domain.GroundSession
import dev.zen.feature.sequences.domain.InputAuthority
import dev.zen.feature.sequences.domain.KnockPair
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.groundAuthority
import dev.zen.feature.sequences.domain.groundEstimate
import dev.zen.feature.sequences.domain.groundHash
import dev.zen.feature.sequences.domain.waveConfig
import dev.zen.feature.sequences.session.groundRoute
import dev.zen.feature.sequences.session.groundWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json

class GroundAccess(val dao: SequenceDao, val haptics: HapticCuePlayer, val start: (SequenceId, SadhanaDepth, GroundArm) -> Unit)
val LocalGroundAccess = staticCompositionLocalOf<GroundAccess?> { null }

private suspend fun Context.example(route: String, threshold: Double, profile: GroundProfile? = null): KnockPair {
    val detector = GroundKeyRecognizer(threshold, profile)
    val pairs = mutableListOf<KnockPair>()
    groundWindow(5000, route) { p ->
        check(!GroundInterference.masked(p.ms))
        detector.push(p)?.let { pairs += it }
        check(!detector.suspended && detector.rejected == 0)
    }
    return pairs.single()
}

private suspend fun Context.calibrate(route: String, haptics: HapticCuePlayer, prompt: (String) -> Unit): GroundProfile {
    val quiet = mutableListOf<Double>()
    val baseline = GroundKeyRecognizer(0.5)
    prompt("Keep the surface quiet for 5 seconds.")
    groundWindow(5000, route) { p ->
        baseline.push(p)
        check(!baseline.suspended && !GroundInterference.masked(p.ms))
        quiet += baseline.level
    }
    val threshold = requireNotNull(GroundCalibration.threshold(quiet))
    var ringing = 300L
    val pairs = List(5) { i ->
        prompt("Pair ${i + 1} of 5 · Make one gentle double knock now. Wait for the tick.")
        val pair = example(route, threshold)
        val tick = android.os.SystemClock.elapsedRealtime()
        haptics.beadTick()
        prompt("Rest until the next prompt.")
        // Only measure the decay. These samples can never be classified as commands.
        val tail = GroundKeyRecognizer(0.5)
        groundWindow(1700, route) { p ->
            tail.push(p)
            if (tail.level >= threshold) ringing = maxOf(ringing, p.ms - tick + 300)
        }
        check(ringing <= 1700)
        pair
    }
    prompt("Move normally for 15 seconds without giving a command.")
    var noise = 0.0
    val probe = GroundKeyRecognizer(threshold)
    groundWindow(15000, route) { p ->
        check(probe.push(p) == null && !probe.suspended && !GroundInterference.masked(p.ms))
        noise = maxOf(noise, probe.level)
    }
    return requireNotNull(GroundCalibration.fit(threshold, pairs, noise)).copy(ringingMs = ringing)
}

private enum class Setup { CHOOSE, CALIBRATE, REHEARSE, CONFIRM, SAVE }

@Composable
fun GroundSetup(sequence: MeditationSequence, depth: SadhanaDepth, access: GroundAccess, close: () -> Unit) {
    val context = LocalContext.current
    val scaled = remember(sequence, depth) { SadhanaScaler.scale(sequence, depth) }
    val route = remember { context.groundRoute() }
    val id = remember { route.groundHash() }
    var mode by remember { mutableStateOf(GroundMode.COUNT) }
    var resume by remember { mutableStateOf(false) }
    var profile by remember { mutableStateOf<GroundProfile?>(null) }
    var saved by remember { mutableStateOf<GroundProfile?>(null) }
    var step by remember { mutableStateOf(Setup.CHOOSE) }
    var message by remember { mutableStateOf("") }
    val estimate = scaled.groundEstimate(mode)
    val valid = estimate in 1..GroundSession.LIMIT && access.haptics.capabilities.supportsFeatherCues
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { close() }
    LaunchedEffect(id) {
        val previous = access.dao.getStagesForSequence(sequence.id.value).mapNotNull { it.inputPolicyJson }
        if (previous.contains(BOUNDARY_INTENT)) mode = GroundMode.BOUNDARY
        val row = access.dao.groundProfile(id)
        if (row?.algorithmVersion == 1) saved = runCatching { Json.decodeFromString(GroundProfile.serializer(), row.configJson) }.getOrNull()
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        LaunchedEffect(step) {
            if (step == Setup.CHOOSE || step == Setup.CONFIRM) return@LaunchedEffect
            view.keepScreenOn = true
            try {
                if (step == Setup.SAVE) {
                    val accepted = requireNotNull(profile)
                    check(context.groundRoute() == route)
                    val intents = scaled.stages.associate { stage ->
                        stage.id.value to when (stage.spec.groundAuthority(mode)) {
                            InputAuthority.REPEAT_WAIT -> BOUNDARY_INTENT
                            InputAuthority.MANUAL_GROUND -> COUNT_INTENT
                            else -> null
                        }
                    }
                    access.dao.rememberGround(GroundKeyProfile(id, "Current case and surface", Json.encodeToString(GroundProfile.serializer(), accepted), 1, System.currentTimeMillis()), sequence.id.value, intents)
                    close()
                    access.start(sequence.id, depth, GroundArm(mode, accepted, resume, scaled.stages.toString().groundHash(), route))
                } else {
                    message = "Settle into your usual posture. Keep the phone still."
                    delay(2000)
                    if (step == Setup.CALIBRATE) {
                        profile = context.calibrate(route, access.haptics) { message = it }
                        message = "Calibration complete. Rehearse in your usual posture."
                        step = Setup.CHOOSE
                    } else {
                        val current = requireNotNull(profile)
                        message = "Make one gentle pair now. Keep your hands in position and notice the feedback."
                        context.example(route, current.threshold, current)
                        if (mode == GroundMode.COUNT) access.haptics.beadTick() else access.haptics.pausedCue()
                        step = Setup.CONFIRM
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message = "Ground Key unavailable. Check the surface and unplug the phone. Use ordinary controls if gentle movement does not work."
                profile = null
                step = Setup.CHOOSE
            } finally {
                view.keepScreenOn = false
            }
        }
        Surface {
            Column(Modifier.systemBarsPadding().padding(18.dp)) {
                Text("Ground Key", style = PracticeHeading)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (step == Setup.CHOOSE) {
                        Text("Developer trial · ${sequence.name} · ${depth.name.lowercase()}")
                        Text("Place the unplugged phone securely, screen up on a rigid surface near your foot. Keep it away from water, edges, cables and bedding. Never put it under your foot. Keep your usual posture and never stamp harder.")
                        Text("Two gentle knocks 140–300 ms apart give one command. Choose one action for this sit.")
                        Text("Calibration takes about a minute. Rest for 5 seconds, give five pairs when prompted, then move normally for 15 seconds.")
                        GroundOption("Count my beads", mode == GroundMode.COUNT) { mode = GroundMode.COUNT }
                        GroundOption("Pause at the next boundary", mode == GroundMode.BOUNDARY) { mode = GroundMode.BOUNDARY }
                        scaled.stages.forEachIndexed { index, stage ->
                            val spec = stage.spec
                            val action = when {
                                spec.waveConfig != null -> "Off · Continuous Wave can mask knocks"
                                spec is StageSpec.OpenHorizon -> "Off · Finish with ordinary controls"
                                spec is StageSpec.Count && mode == GroundMode.COUNT -> "One pair counts one bead"
                                spec is StageSpec.Rounds && mode == GroundMode.BOUNDARY -> "Pair to wait after this step, again to cancel. Off during breaks and before the final bell."
                                else -> "Off · Ordinary controls"
                            }
                            Text("${index + 1}. ${stage.name} · $action")
                        }
                        Text("Listening lasts up to 60 minutes total. Taps and Volume Down stay available for manual beads.")
                        GroundOption("Listen for a resume pair during pauses · 5 min total", resume) { resume = !resume }
                        Text("When listening is off or expires, use Resume on the phone.")
                        if (message.isNotEmpty()) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        if (!valid) {
                            Text("Unavailable for this choice. Check for a compatible stage, tactile feedback and a sensing estimate within 60 minutes.")
                        } else {
                            if (saved != null && profile == null) {
                                OutlinedButton(onClick = {
                                    profile = saved
                                    message = ""
                                }) { Text("Reuse the same case and surface") }
                            }
                            Button(onClick = { step = Setup.CALIBRATE }) { Text(if (profile == null) "Calibrate" else "Recalibrate") }
                            if (profile != null) Button(onClick = { step = Setup.REHEARSE }) { Text("Rehearse in my posture") }
                        }
                    } else if (step == Setup.CONFIRM) {
                        Text("Could you feel the confirmation without looking? Only continue if the movement was comfortable. Start saves the calibration settings on this phone.")
                        Button(onClick = { step = Setup.SAVE }) { Text("I felt it · Start this sit") }
                    } else {
                        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, style = MaterialTheme.typography.titleLarge)
                    }
                }
                TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Use taps/Volume Down instead") }
            }
        }
    }
}

@Composable private fun GroundOption(label: String, selected: Boolean, choose: () -> Unit) {
    OutlinedButton(onClick = choose, modifier = Modifier.fillMaxWidth()) { Text(if (selected) "Selected · $label" else label) }
}

private const val BOUNDARY_INTENT = """{"ground":"boundary"}"""
private const val COUNT_INTENT = """{"ground":"count"}"""
