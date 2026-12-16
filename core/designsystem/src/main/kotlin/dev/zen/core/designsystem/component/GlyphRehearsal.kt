package dev.zen.core.designsystem.component

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zen.core.common.BlindInputAction
import dev.zen.core.common.BlindInputMode
import dev.zen.core.common.PhenomenonTag
import kotlinx.coroutines.delay

@Composable
fun GlyphRehearsal(enabled: Boolean, change: (Boolean) -> Unit, preview: (PhenomenonTag) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text("Silent Glyphs", style = MaterialTheme.typography.titleMedium)
        Text("A tap saves a plain bookmark. Choose a label in revealed controls or change it in the morning.")
        TextButton(onClick = { open = true }) { Text("Rehearse gestures · 30 s") }
        if (enabled) TextButton(onClick = { change(false) }) { Text("Turn off glyph gestures") }
    }
    if (!open) return
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    var step by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf("") }
    val guide = PhenomenonTag.entries.getOrNull(step)
    val field = rememberBlindInputController(
        mode = BlindInputMode.NIGHT_ACTIVE,
        onGlyph = { tag ->
            if (manager?.isTouchExplorationEnabled != true) {
                result = tag.label
                preview(tag)
            }
        },
    ) { action ->
        if (action == BlindInputAction.NIGHT_BOOKMARK) result = "Plain bookmark"
    }
    LaunchedEffect(guide) {
        if (guide != null) {
            preview(guide)
            delay(6000)
            result = ""
            step++
        }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Rehearse Silent Glyphs") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Nothing is saved here. Start near the centre. Swipe 24–96 dp in 80–450 ms. Hold for 900 ms to reveal controls at night.")
                Text(
                    guide?.let { "${it.instruction} · ${it.label}" } ?: "Try any gesture or replay a pattern.",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Box(
                    Modifier.fillMaxWidth().height(184.dp).background(MaterialTheme.colorScheme.surfaceVariant)
                        .then(if (manager?.isTouchExplorationEnabled == true) Modifier else Modifier.blindInputSurface(field)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (field.state.revealed) {
                        TextButton(onClick = field::hideControls) { Text("Controls revealed · retry") }
                    } else {
                        Text(result.ifBlank { "Practice here" })
                    }
                }
                PhenomenonTag.entries.forEach { tag ->
                    TextButton(onClick = { preview(tag) }) { Text("${tag.instruction} · ${tag.label}") }
                }
            }
        },
        confirmButton = {
            if (guide == null) {
                TextButton(onClick = {
                    change(true)
                    open = false
                }) { Text("Enable gestures") }
            }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Close") } },
    )
}
