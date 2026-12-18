package dev.zen.feature.sequences.ui.rehearse

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.zen.core.common.BlindInputEvent
import dev.zen.feature.sequences.domain.CrossingPractice
import dev.zen.feature.sequences.domain.StageSpec
import kotlinx.coroutines.delay

/**
 * Full-screen crossing practice. Pointers go through [CrossingPractice]. Nothing is saved.
 */
@Composable
fun CrossingRehearsal(
    from: StageSpec,
    to: StageSpec,
    bellId: String,
    activePractice: Boolean,
    onDone: () -> Unit,
    onListen: (String) -> Unit,
    onStopListen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var epoch by remember { mutableIntStateOf(0) }
    val practice = remember(from, to, bellId, epoch) { CrossingPractice(from, to, bellId) }
    var phase by remember(from, to, epoch) { mutableStateOf(if (practice.finished) "reveal" else "brief") }
    var explanation by remember(from, to, epoch) { mutableStateOf(practice.explanation) }
    DisposableEffect(Unit) {
        onDispose { onStopListen() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (phase == "dark") {
            practice.cancel("Practice stopped when the screen left.")
            explanation = practice.explanation
            phase = "reveal"
            onStopListen()
        }
    }
    LaunchedEffect(activePractice) {
        if (activePractice && phase != "reveal") {
            practice.cancel("Practice stopped because a sit is running.")
            explanation = practice.explanation
            phase = "reveal"
            onStopListen()
        }
    }
    LaunchedEffect(phase, epoch) {
        if (phase != "dark") return@LaunchedEffect
        val started = SystemClock.uptimeMillis()
        while (phase == "dark" && !practice.finished) {
            delay(100)
            val now = SystemClock.uptimeMillis() - started
            if (practice.tick(now)) {
                explanation = practice.explanation
                phase = "reveal"
            }
        }
    }
    Column(modifier.fillMaxWidth().testTag("crossing_rehearsal"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Practice only", style = MaterialTheme.typography.titleLarge)
        Text("Nothing is saved. No alarm, microphone, or journal row.")
        if (phase == "brief") {
            Text(if (practice.kind == CrossingPractice.Kind.TIMED_INTO_COUNT) "Timed into count" else "Count into timed")
            TextButton({ phase = "dark" }, Modifier.testTag("rehearse_begin")) { Text("Close eyes and try") }
            TextButton({ onListen(bellId) }, Modifier.testTag("rehearse_listen")) { Text("Listen") }
            TextButton(onDone, Modifier.testTag("rehearse_cancel")) { Text("Cancel") }
        } else if (phase == "reveal") {
            Text(explanation.orEmpty(), Modifier.testTag("rehearse_explanation"))
            TextButton({
                explanation = null
                phase = "brief"
                epoch++
            }, Modifier.testTag("rehearse_repeat")) { Text("Repeat") }
            TextButton(onDone, Modifier.testTag("rehearse_done")) { Text("Done") }
        }
    }
    if (phase == "dark") {
        Dialog(
            onDismissRequest = {
                practice.cancel("Practice stopped.")
                explanation = practice.explanation
                phase = "reveal"
                onStopListen()
            },
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
        ) {
            RehearsalSurface(practice, epoch) { text ->
                explanation = text
                phase = "reveal"
            }
        }
    }
}

@Composable
private fun RehearsalSurface(practice: CrossingPractice, epoch: Int, onFinish: (String) -> Unit) {
    val density = LocalDensity.current
    val started = remember(epoch) { SystemClock.uptimeMillis() }
    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("rehearse_dark").pointerInput(epoch) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val now = { SystemClock.uptimeMillis() - started }
                val toDp = { px: Float -> with(density) { px.toDp().value } }
                practice.dispatch(
                    BlindInputEvent.PointerDown(0, toDp(down.position.x), toDp(down.position.y), now()),
                    now(),
                )
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    val at = now()
                    if (!change.pressed) {
                        val done = practice.dispatch(
                            BlindInputEvent.PointerUp(0, toDp(change.position.x), toDp(change.position.y), at),
                            at,
                        )
                        if (done) onFinish(practice.explanation.orEmpty())
                        break
                    } else {
                        practice.dispatch(
                            BlindInputEvent.PointerMove(0, toDp(change.position.x), toDp(change.position.y), at),
                            at,
                        )
                    }
                }
            }
        },
    ) {
        TextButton({
            val at = SystemClock.uptimeMillis() - started
            practice.dispatch(BlindInputEvent.PointerDown(1, 20f, 20f, at), at)
            val done = practice.dispatch(BlindInputEvent.PointerUp(1, 20f, 20f, at + 80), at + 80)
            if (done) onFinish(practice.explanation.orEmpty())
        }, Modifier.padding(24.dp).testTag("rehearse_next")) {
            Text("Next", color = Color(0xFFE05A00))
        }
    }
}
