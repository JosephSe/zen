package dev.zen.feature.liminal.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.PendingDeletion
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.domain.NightRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class NightHistoryUiState(
    val loading: Boolean = true,
    /** Newest first, without nights the user just deleted. */
    val nights: List<NightRecord> = emptyList(),
    /** The night just deleted; non-null while the Undo snackbar should show. */
    val pendingDelete: NightRecord? = null,
) {
    val nightCount: Int get() = nights.size
    val bookmarkCount: Int get() = nights.sumOf { it.bookmarksCount }
}

@HiltViewModel
class NightHistoryViewModel
@Inject
constructor(
    private val history: NightHistoryRepository,
    @ApplicationScope appScope: CoroutineScope,
) : ViewModel() {
    // The night (and its voice memos) is only deleted once Undo is no longer offered, on the app
    // scope so the delete still lands after the screen closes.
    private val deletion = PendingDeletion(appScope) { history.deleteNight(it) }

    init {
        addCloseable { deletion.commitPending() }
    }

    val uiState: StateFlow<NightHistoryUiState> =
        combine(history.observeNightsWithEvents(), deletion.hiddenIds, deletion.pendingId) { nights, hidden, pending ->
            NightHistoryUiState(
                loading = false,
                nights = nights.filterNot { it.id in hidden },
                pendingDelete = pending?.let { id -> nights.firstOrNull { it.id == id } },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), NightHistoryUiState())

    fun delete(id: Long) = deletion.request(id)

    fun undoDelete(id: Long) = deletion.undo(id)

    /** The Undo snackbar for night [id] went away without Undo. */
    fun commitDelete(id: Long) = deletion.commitPending(id)

    /** The user is leaving the list, so a pending delete can no longer be undone. */
    fun commitDelete() = deletion.commitPending()
}
