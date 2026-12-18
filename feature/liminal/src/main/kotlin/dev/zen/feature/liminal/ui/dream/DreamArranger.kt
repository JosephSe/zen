package dev.zen.feature.liminal.ui.dream

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.entity.DreamFragmentGroupEntity
import dev.zen.core.database.entity.DreamFragmentMemberEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DreamSlip(val eventId: Long, val label: String, val atWall: Long)

data class DreamArrangerState(
    val slips: List<DreamSlip> = emptyList(),
    val order: List<Long> = emptyList(),
    val title: String = "",
    val saved: Boolean = false,
    val showClock: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class DreamArrangerViewModel @Inject constructor(
    private val dao: LiminalDao,
) : ViewModel() {
    private val _state = MutableStateFlow(DreamArrangerState())
    val state = _state.asStateFlow()

    fun load(nightId: Long) {
        viewModelScope.launch {
            val events = dao.eventsFor(nightId)
            val slips = events.filter { it.kind == "USER_BOOKMARK" }.map {
                DreamSlip(it.id, if (it.audioMemoPath != null) "Voice" else "Mark", it.atWall)
            }
            val existing = dao.fragmentGroups(nightId).firstOrNull()
            val members = existing?.let { dao.fragmentMembers(it.id).map { member -> member.eventId } }.orEmpty()
            val known = slips.map { it.eventId }.toSet()
            _state.value = DreamArrangerState(
                slips = slips,
                order = members.filter { it in known }.ifEmpty { slips.map { it.eventId } },
                title = existing?.title.orEmpty(),
            )
        }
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
        _state.value = now.copy(order = moveSlip(now.order, index, earlier), saved = false)
    }

    fun showClock(on: Boolean) {
        _state.value = _state.value.copy(showClock = on)
    }

    fun save(nightId: Long) {
        val now = _state.value
        if (now.title.isBlank() || now.order.isEmpty()) {
            _state.value = now.copy(message = "Choose a title and at least one slip.")
            return
        }
        viewModelScope.launch {
            val owned = dao.eventsFor(nightId).map { it.id }.toSet()
            if (now.order.any { it !in owned }) {
                _state.value = now.copy(message = "A slip is not from this night.")
                return@launch
            }
            dao.fragmentGroups(nightId).forEach { dao.deleteFragmentGroup(it.id) }
            val group = dao.insertFragmentGroup(DreamFragmentGroupEntity(nightId = nightId, title = now.title.trim(), sortOrder = 0))
            dao.insertFragmentMembers(now.order.mapIndexed { index, id -> DreamFragmentMemberEntity(groupId = group, eventId = id, sortOrder = index) })
            _state.value = now.copy(saved = true, message = "Saved in the order you chose.")
        }
    }
}

@Composable
fun DreamArranger(nightId: Long, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val model = hiltViewModel<DreamArrangerViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(nightId) { model.load(nightId) }
    val byId = remember(state.slips) { state.slips.associateBy { it.eventId } }
    Column(modifier.fillMaxWidth().testTag("dream_arranger"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Arrange fragments", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = state.title,
            onValueChange = model::title,
            label = { Text("Title") },
            modifier = Modifier.fillMaxWidth().testTag("dream_title"),
        )
        val shown = if (state.showClock) state.order.sortedBy { byId[it]?.atWall ?: Long.MAX_VALUE } else state.order
        shown.forEachIndexed { index, id ->
            val slip = byId[id] ?: return@forEachIndexed
            Row(Modifier.fillMaxWidth().testTag("dream_slip_$index")) {
                Text("${index + 1}. ${slip.label}" + if (state.showClock) "" else "", modifier = Modifier.weight(1f))
                TextButton({ model.move(state.order.indexOf(id), earlier = true) }, Modifier.testTag("dream_earlier_$index")) { Text("Earlier") }
                TextButton({ model.move(state.order.indexOf(id), earlier = false) }, Modifier.testTag("dream_later_$index")) { Text("Later") }
            }
        }
        state.message?.let { Text(it, Modifier.testTag("dream_message")) }
        TextButton({ model.showClock(!state.showClock) }, Modifier.testTag("dream_evidence")) {
            Text(if (state.showClock) "Hide the clock" else "Show evidence")
        }
        TextButton({ model.save(nightId) }, Modifier.testTag("dream_save")) { Text("Save order") }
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
