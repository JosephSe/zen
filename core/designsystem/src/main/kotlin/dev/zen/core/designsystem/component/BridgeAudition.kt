package dev.zen.core.designsystem.component

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun BridgeAudition(pitch: String, start: () -> Unit, stop: () -> Unit) {
    val play = rememberUpdatedState(start)
    val end = rememberUpdatedState(stop)
    DisposableEffect(pitch) { onDispose { end.value() } }
    Text(
        "Hold to hear strike-free $pitch",
        Modifier.semantics {
            role = Role.Button
            customActions = listOf(
                CustomAccessibilityAction("Start strike-free $pitch") {
                    play.value()
                    true
                },
                CustomAccessibilityAction("Stop strike-free $pitch") {
                    end.value()
                    true
                },
            )
        }.pointerInput(pitch) {
            detectTapGestures(onPress = {
                play.value()
                try {
                    tryAwaitRelease()
                } finally {
                    end.value()
                }
            })
        }.padding(16.dp),
    )
}
