package dev.zen.feature.sequences.ui.rehearse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.zen.core.common.BlindInputAction
import dev.zen.core.common.BlindInputEvent
import dev.zen.core.common.BlindInputMode
import dev.zen.core.common.BlindInputReducer

/**
 * Isolated crossing practice. The reducer accepts or rejects the tap. Nothing here is written
 * to a session, a log, or an alarm.
 */
@Composable
fun CrossingRehearsal(
    onDone: () -> Unit,
    onListen: () -> Unit,
    onStopListen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var kind by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("brief") }
    var explanation by remember { mutableStateOf<String?>(null) }
    val reducer = remember(kind) { BlindInputReducer(if (kind == 0) BlindInputMode.COUNT_SIT else BlindInputMode.OTHER_SIT) }
    DisposableEffect(Unit) {
        onDispose { onStopListen() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (phase == "dark") {
            explanation = "Practice stopped when the screen left."
            phase = "reveal"
            onStopListen()
        }
    }
    LaunchedEffect(phase, kind) {
        if (phase == "dark" && kind == 1) {
            kotlinx.coroutines.delay(2_000)
            if (phase == "dark") {
                explanation = "Two seconds of the timed stage passed. The next tap would start the count."
                phase = "reveal"
            }
        }
    }
    Column(modifier.fillMaxWidth().testTag("crossing_rehearsal"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Practice only", style = MaterialTheme.typography.titleLarge)
        Text("Nothing is saved. No alarm, microphone, or journal row.")
        if (phase == "brief") {
            TextButton({ kind = 0 }, Modifier.testTag("rehearse_count_to_timed")) { Text(if (kind == 0) "Count into timed" else "Count into timed") }
            TextButton({ kind = 1 }, Modifier.testTag("rehearse_timed_to_count")) { Text(if (kind == 1) "Timed into count · selected" else "Timed into count") }
            TextButton({ phase = "dark" }, Modifier.testTag("rehearse_begin")) { Text("Close eyes and try") }
            TextButton(onListen, Modifier.testTag("rehearse_listen")) { Text("Listen") }
            TextButton(onDone, Modifier.testTag("rehearse_cancel")) { Text("Cancel") }
        } else if (phase == "reveal") {
            Text(explanation.orEmpty(), Modifier.testTag("rehearse_explanation"))
            TextButton({
                explanation = null
                phase = "brief"
            }, Modifier.testTag("rehearse_repeat")) { Text("Repeat") }
            TextButton(onDone, Modifier.testTag("rehearse_done")) { Text("Done") }
        } else {
            Column(
                Modifier.fillMaxWidth().height(160.dp).background(Color.Black).padding(12.dp).testTag("rehearse_dark"),
            ) {
                Text("Dark", color = Color(0xFF6E3200))
            }
            TextButton({
                val now = 1_000L
                reducer.dispatch(BlindInputEvent.PointerDown(0, 20f, 20f, now))
                val action = reducer.dispatch(BlindInputEvent.PointerUp(0, 20f, 20f, now + 80))
                explanation = when {
                    kind == 0 && action == BlindInputAction.COUNT_TAP -> "Your tap finished the mala. Nothing else is needed."
                    kind == 0 -> "That contact was not accepted as a count."
                    action == BlindInputAction.COUNT_TAP -> "That tap started the next count."
                    else -> "The timed stage is still running. Wait, or try the count again."
                }
                phase = "reveal"
            }, Modifier.testTag("rehearse_next")) { Text("Next") }
            TextButton({
                phase = "brief"
                onStopListen()
            }) { Text("Leave") }
        }
    }
}
