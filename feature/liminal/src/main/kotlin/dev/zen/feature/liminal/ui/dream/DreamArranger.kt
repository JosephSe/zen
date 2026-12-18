package dev.zen.feature.liminal.ui.dream

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.database.dao.LiminalDao
import dev.zen.feature.liminal.data.VoiceMemoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Date
import javax.inject.Inject

data class DreamSlip(
    val eventId: Long,
    val preview: String,
    val atWall: Long,
    val memo: String? = null,
)

data class DreamGroupUi(val id: Long, val title: String, val order: List<Long>)

data class DreamArrangerState(
    val slips: List<DreamSlip> = emptyList(),
    val groups: List<DreamGroupUi> = emptyList(),
    val groupId: Long? = null,
    val order: List<Long> = emptyList(),
    val title: String = "",
    val saved: Boolean = false,
    val showClock: Boolean = false,
    val message: String? = null,
    val canUndo: Boolean = false,
)

@HiltViewModel
class DreamArrangerViewModel @Inject constructor(
    private val dao: LiminalDao,
    private val player: VoiceMemoPlayer,
) : ViewModel() {
    private val _state = MutableStateFlow(DreamArrangerState())
    val state = _state.asStateFlow()
    private var nightId: Long = 0L
    private var removed: Pair<String, List<Long>>? = null

    fun load(nightId: Long) {
        this.nightId = nightId
        viewModelScope.launch { publish(nightId, keepSelection = null) }
    }

    private suspend fun publish(nightId: Long, keepSelection: Long?) {
        val events = dao.eventsFor(nightId)
        val slips = events.filter { it.kind == "USER_BOOKMARK" }.map { event ->
            val words = event.eventDetail?.take(80)?.ifBlank { null }
                ?: event.phenomenonTag?.takeIf { it.isNotBlank() }
                ?: if (event.audioMemoPath != null) "Voice" else "Mark"
            DreamSlip(event.id, words, event.atWall, event.audioMemoPath)
        }
        val groups = dao.fragmentGroups(nightId).map { group ->
            DreamGroupUi(group.id, group.title, dao.fragmentMembers(group.id).map { it.eventId })
        }
        val selected = groups.find { it.id == keepSelection } ?: groups.firstOrNull()
        val known = slips.map { it.eventId }.toSet()
        _state.value = DreamArrangerState(
            slips = slips,
            groups = groups,
            groupId = selected?.id,
            order = selected?.order?.filter { it in known }.orEmpty(),
            title = selected?.title.orEmpty(),
        )
    }

    fun selectGroup(id: Long) {
        val group = _state.value.groups.find { it.id == id } ?: return
        _state.value = _state.value.copy(groupId = id, title = group.title, order = group.order, saved = false, message = null)
    }

    fun newGroup() {
        _state.value = _state.value.copy(groupId = null, title = "", order = emptyList(), saved = false, message = null)
    }

    fun title(value: String) {
        _state.value = _state.value.copy(title = value.take(80), saved = false)
    }

    fun toggle(id: Long) {
        val now = _state.value
        val order = if (id in now.order) now.order - id else now.order + id
        _state.value = now.copy(order = order, saved = false)
    }

    fun move(index: Int, earlier: Boolean) {
        val now = _state.value
        val next = moveSlip(now.order, index, earlier)
        val moved = next != now.order
        _state.value = now.copy(
            order = next,
            saved = false,
            message = if (moved) "Moved ${if (earlier) "earlier" else "later"}." else now.message,
        )
    }

    fun showClock(on: Boolean) {
        _state.value = _state.value.copy(showClock = on)
    }

    fun play(memo: String) {
        viewModelScope.launch {
            val started = player.play(memo, 0L, onComplete = {}, onInterrupted = {})
            _state.value = _state.value.copy(message = if (started) "Playing the recording." else "The recording could not play.")
        }
    }

    fun save() {
        val now = _state.value
        if (now.title.isBlank() || now.order.isEmpty()) {
            _state.value = now.copy(message = "Choose a title and at least one slip.", saved = false)
            return
        }
        viewModelScope.launch {
            val savedId = runCatching {
                dao.saveFragmentGroup(nightId, now.groupId, now.title, now.order)
            }.getOrElse {
                _state.value = now.copy(saved = false, message = "Could not save. The previous arrangement is unchanged.")
                return@launch
            }
            publish(nightId, savedId)
            _state.value = _state.value.copy(saved = true, message = "Saved in the order you chose.")
        }
    }

    fun delete() {
        val now = _state.value
        val id = now.groupId ?: return
        removed = now.title to now.order
        viewModelScope.launch {
            dao.deleteFragmentGroup(id)
            publish(nightId, null)
            _state.value = _state.value.copy(
                message = "That arrangement was removed. The night's marks are unchanged.",
                canUndo = true,
            )
        }
    }

    fun undoDelete() {
        val (title, order) = removed ?: return
        removed = null
        viewModelScope.launch {
            val id = runCatching { dao.saveFragmentGroup(nightId, null, title, order) }.getOrNull()
            publish(nightId, id)
            _state.value = _state.value.copy(
                message = if (id == null) "Could not restore that arrangement." else "Restored.",
                canUndo = false,
                saved = id != null,
            )
        }
    }

    override fun onCleared() {
        player.release()
    }
}

@Composable
fun DreamArranger(nightId: Long, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val model = hiltViewModel<DreamArrangerViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(nightId) { model.load(nightId) }
    val byId = state.slips.associateBy { it.eventId }
    val context = LocalContext.current
    val clock = DateFormat.getTimeFormat(context)
    Column(modifier.fillMaxWidth().testTag("dream_arranger"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Arrange fragments", style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.groups.forEach { group ->
                TextButton({ model.selectGroup(group.id) }, Modifier.testTag("dream_group_${group.id}")) {
                    Text(if (group.id == state.groupId) group.title else group.title)
                }
            }
            TextButton(model::newGroup, Modifier.testTag("dream_new_group")) { Text("New group") }
        }
        OutlinedTextField(
            value = state.title,
            onValueChange = model::title,
            label = { Text("Title") },
            modifier = Modifier.fillMaxWidth().testTag("dream_title"),
        )
        Text("Remembered order", style = MaterialTheme.typography.titleMedium)
        state.order.forEachIndexed { index, id ->
            val slip = byId[id] ?: return@forEachIndexed
            Row(Modifier.fillMaxWidth().testTag("dream_slip_$index")) {
                Text("${index + 1}. ${slip.preview}", modifier = Modifier.weight(1f))
                TextButton(
                    { model.move(index, earlier = true) },
                    enabled = index > 0,
                    modifier = Modifier.testTag("dream_earlier_$index"),
                ) { Text("Earlier") }
                TextButton(
                    { model.move(index, earlier = false) },
                    enabled = index < state.order.lastIndex,
                    modifier = Modifier.testTag("dream_later_$index"),
                ) { Text("Later") }
            }
        }
        Text("Slips", style = MaterialTheme.typography.titleMedium)
        state.slips.forEach { slip ->
            val selected = slip.eventId in state.order
            Row(
                Modifier.fillMaxWidth().selectable(selected, role = Role.Checkbox) { model.toggle(slip.eventId) }
                    .testTag("dream_pick_${slip.eventId}"),
            ) {
                Text(if (selected) "Selected · ${slip.preview}" else slip.preview, modifier = Modifier.weight(1f))
                slip.memo?.let { memo ->
                    TextButton({ model.play(memo) }, Modifier.testTag("dream_play_${slip.eventId}")) { Text("Play") }
                }
            }
        }
        if (state.showClock) {
            Text("Clock order", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("dream_clock_order"))
            state.slips.sortedBy { it.atWall }.forEach { slip ->
                Text("${clock.format(Date(slip.atWall))}  ${slip.preview}", Modifier.testTag("dream_clock_${slip.eventId}"))
            }
        }
        state.message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("dream_message")) }
        TextButton({ model.showClock(!state.showClock) }, Modifier.testTag("dream_evidence")) {
            Text(if (state.showClock) "Hide the clock" else "Show evidence")
        }
        TextButton(model::save, Modifier.testTag("dream_save")) { Text("Save order") }
        if (state.groupId != null) {
            TextButton(model::delete, Modifier.testTag("dream_delete")) { Text("Delete this group") }
            if (state.canUndo) {
                TextButton(model::undoDelete, Modifier.testTag("dream_undo")) { Text("Undo") }
            }
        }
        TextButton(onClose, Modifier.testTag("dream_close")) { Text("Close") }
    }
}

internal fun moveSlip(ids: List<Long>, index: Int, earlier: Boolean): List<Long> {
    if (index !in ids.indices) return ids
    val target = if (earlier) index - 1 else index + 1
    if (target !in ids.indices) return ids
    val out = ids.toMutableList()
    val item = out.removeAt(index)
    out.add(target, item)
    return out
}
