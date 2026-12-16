package dev.zen.feature.liminal.ui.summary

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.zen.core.common.PhenomenonTag
import dev.zen.feature.liminal.domain.NightLogEvent

@Composable
internal fun BookmarkReport(event: NightLogEvent, time: String, save: (String, PhenomenonTag?, String?) -> Unit) {
    val id = event.eventUuid ?: return
    val original = PhenomenonTag.entries.find { it.name == event.originalTag }
    val current = PhenomenonTag.entries.find { it.name == event.phenomenonTag }
    var changing by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var detail by remember(event.eventDetail) { mutableStateOf(event.eventDetail.orEmpty()) }
    Column {
        Text("$time · You marked: ${current?.label ?: "Unclassified"}", style = MaterialTheme.typography.titleMedium)
        val source = when (event.inputSource) {
            "WRIST" -> "Watch"
            "PHONE_VOICE" -> "Voice memo"
            "LEGACY" -> "Earlier night"
            else -> "Phone"
        }
        val delay = event.captureUncertaintyMs?.takeIf { it > 0 }?.let { " · received after $it ms or more" }.orEmpty()
        Text("Self-reported · $source$delay")
        if (event.editedAtWall != null || original != current) {
            Text("Originally ${original?.label ?: "Unclassified"}" + (event.editedAtWall?.let { " · edited ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))}" } ?: ""))
        }
        if (!writing) event.eventDetail?.let { Text(it) }
        Row {
            TextButton(onClick = { changing = !changing }) { Text("Change") }
            TextButton(onClick = { writing = !writing }) { Text(if (event.eventDetail == null) "Add detail" else "Edit detail") }
        }
        if (changing) {
            (PhenomenonTag.entries + null).forEach { tag ->
                TextButton(onClick = {
                    save(id, tag, event.eventDetail)
                    changing = false
                }) { Text(tag?.label ?: "Keep unclassified") }
            }
        }
        if (writing) {
            OutlinedTextField(value = detail, onValueChange = { detail = it }, label = { Text("Your description") })
            TextButton(onClick = {
                save(id, current, detail)
                writing = false
            }) { Text("Save detail") }
        }
    }
}
