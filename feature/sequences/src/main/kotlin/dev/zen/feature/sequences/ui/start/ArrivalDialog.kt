package dev.zen.feature.sequences.ui.start

import android.content.pm.ApplicationInfo
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.zen.core.designsystem.component.ArrivalCadence
import dev.zen.core.designsystem.component.MarkInhale
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.feature.sequences.domain.ArrivalObservation
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.ArrivalQualityGate
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.WaveModality
import kotlin.math.roundToLong

val LocalArrivalStart = staticCompositionLocalOf<((SequenceId, SadhanaDepth, ArrivalPreludePlan) -> Unit)?> { null }
val LocalArrivalTick = staticCompositionLocalOf<() -> Unit> { {} }

private enum class Step { CHOICE, MARK, PLACEMENT, OBSERVE, PREVIEW, EDIT, UNKNOWN }

@Composable
internal fun ArrivalDialog(
    wave: PranicWaveConfig? = null,
    onDismiss: () -> Unit,
    onPlan: (ArrivalPreludePlan?) -> Unit = {},
    onAfter: ((ArrivalObservation, Boolean) -> Unit)? = null,
) {
    var step by remember { mutableStateOf(Step.CHOICE) }
    var taps by remember { mutableStateOf(emptyList<Long>()) }
    var proposal by remember { mutableStateOf<ArrivalObservation?>(null) }
    var seconds by remember { mutableStateOf("") }
    var keep by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf(wave?.let { it.inhaleMs.toDouble() / (it.inhaleMs + it.exhaleMs) } ?: 0.5) }
    var audio by remember { mutableStateOf(false) }
    val tick = LocalArrivalTick.current
    val context = LocalContext.current
    val after = onAfter != null
    fun preview(value: ArrivalObservation?) {
        proposal = value
        keep = false
        seconds = value?.let { (it.cycleMs / 1000.0).toString() }.orEmpty()
        step = if (value == null) Step.UNKNOWN else Step.PREVIEW
    }
    fun choose() {
        taps = emptyList()
        step = Step.CHOICE
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (step == Step.OBSERVE || step == Step.MARK) choose()
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        if (step == Step.OBSERVE) {
            val view = LocalView.current
            LaunchedEffect(Unit) {
                view.keepScreenOn = true
                try {
                    val result = observeRhythm(context)
                    if (step == Step.OBSERVE) preview(result)
                } finally {
                    view.keepScreenOn = false
                }
            }
            Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClickLabel = "Stop") { choose() }.semantics { contentDescription = "Observing resting rhythm" })
            return@Dialog
        }
        Surface(Modifier.fillMaxWidth()) {
            Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (after) "After your sit" else "Arrive first", style = PracticeHeading)
                when (step) {
                    Step.UNKNOWN, Step.CHOICE -> {
                        if (step == Step.UNKNOWN) Text("No clear rhythm—use your own pace.")
                        if (after) {
                            Text("Use the same posture and method as before, if comfortable.")
                        } else {
                            Text("An optional 60-second guide before preparation. Your saved practice stays unchanged.")
                        }
                        Button(onClick = { step = Step.MARK }, modifier = Modifier.fillMaxWidth()) { Text("Tap my rhythm") }
                        OutlinedButton(onClick = {
                            seconds = ""
                            step = Step.EDIT
                        }, modifier = Modifier.fillMaxWidth()) { Text("Enter cycle duration") }
                        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                            OutlinedButton(onClick = { step = Step.PLACEMENT }, modifier = Modifier.fillMaxWidth()) { Text("Observe resting rhythm") }
                        }
                        if (!after) TextButton(onClick = { onPlan(null) }) { Text("Use saved practice") }
                    }

                    Step.PLACEMENT -> {
                        Text("Experimental motion estimate · up to 90 seconds")
                        Text("Sit awake with the unplugged phone supported in your hand or lap where it moves gently with your breath. Avoid pressing it into your body. Breathe normally.")
                        Text("The screen goes black. Tap anywhere to stop. Hand or floor motion can affect the estimate.")
                        Button(onClick = { step = Step.OBSERVE }) { Text("Start observation") }
                    }

                    Step.MARK -> {
                        MarkInhale(taps.size) {
                            taps = taps + SystemClock.elapsedRealtime()
                            if (taps.size == 5) preview(ArrivalQualityGate.marked(taps, System.currentTimeMillis()))
                        }
                        TextButton(onClick = { choose() }) { Text("Stop") }
                    }

                    Step.EDIT -> {
                        OutlinedTextField(
                            value = seconds,
                            onValueChange = { seconds = it.take(8) },
                            singleLine = true,
                            label = { Text("Seconds per cycle · 4 to 20") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        val ms = seconds.replace(',', '.').toDoubleOrNull()?.takeIf { it in 4.0..20.0 }?.let { (it * 1000).roundToLong() }
                        Button(enabled = ms != null, onClick = { ms?.let { preview(ArrivalObservation(it, "ENTERED", 100, System.currentTimeMillis())) } }) { Text("Preview") }
                    }

                    Step.PREVIEW -> {
                        val value = requireNotNull(proposal)
                        Text(value.describe(), style = MaterialTheme.typography.titleMedium)
                        val plan = ArrivalPreludePlan.create(value.cycleMs, share, if (audio) WaveModality.BOTH else WaveModality.HAPTIC, value.takeIf { keep })
                        if (!after) {
                            if (wave != null) Text("The first practice cycle is ${wave.cycleMs / 1000.0} s including any holds. Skip arrival if the change feels abrupt.")
                            if (plan == null) {
                                Text("This ratio leaves less than 2 s for one phase. Adjust the split or skip.")
                            } else {
                                ArrivalCadence(plan.inhaleMs, plan.exhaleMs)
                            }
                            Slider(
                                value = share.toFloat(),
                                onValueChange = { share = it.toDouble() },
                                valueRange = 0.1f..0.9f,
                                modifier = Modifier.semantics { contentDescription = "Inhale share" },
                            )
                            ArrivalChoice("Add audio to haptics", audio) { audio = it }
                            Text("Follow your own pace. If uncomfortable, tap Stop pacing and breathe naturally.")
                        }
                        ArrivalChoice("Keep with sit", keep) { keep = it }
                        Button(onClick = {
                            tick()
                            if (onAfter != null) onAfter(value, keep) else onPlan(plan)
                        }, enabled = after || plan != null, modifier = Modifier.fillMaxWidth()) {
                            Text(if (after) "Done" else "Use suggestion")
                        }
                        TextButton(onClick = { step = Step.EDIT }) { Text("Adjust") }
                        TextButton(onClick = { choose() }) { Text("Try again") }
                    }

                    Step.OBSERVE -> Unit
                }
                TextButton(onClick = { if (after) onDismiss() else onPlan(null) }) { Text("Skip") }
            }
        }
    }
}

@Composable
private fun ArrivalChoice(label: String, checked: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = set).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        Text(label)
    }
}

internal fun ArrivalObservation.describe(): String = when (source) {
    "MOTION" -> "Observed cycle about ${cycleMs / 1000.0} s · $coveragePct% coverage"
    "MARKED" -> "Your marked rhythm · ${cycleMs / 1000.0} s"
    else -> "Your chosen cycle · ${cycleMs / 1000.0} s"
}
