package dev.zen.feature.sequences.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.PendingDeletion
import dev.zen.feature.sequences.data.SessionHistoryRepository
import dev.zen.feature.sequences.domain.SessionRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HistoryUiState(
    val loading: Boolean = true,
    /** Newest first (`session_log` order), without sits the user just deleted. */
    val records: List<SessionRecord> = emptyList(),
    /** The sit just deleted; non-null while the Undo snackbar should show. */
    val pendingDelete: SessionRecord? = null,
) {
    val sitCount: Int get() = records.size
    val totalMeditatedMs: Long get() = records.sumOf { it.meditatedMs }
}

@HiltViewModel
class HistoryViewModel
@Inject
constructor(
    private val history: SessionHistoryRepository,
    @ApplicationScope appScope: CoroutineScope,
) : ViewModel() {
    // Commits run on the app scope so a delete still lands after the screen closes.
    private val deletion = PendingDeletion(appScope) { history.delete(it) }

    init {
        addCloseable { deletion.commitPending() }
    }

    val uiState: StateFlow<HistoryUiState> =
        combine(history.observeHistory(), deletion.hiddenIds, deletion.pendingId) { records, hidden, pending ->
            HistoryUiState(
                loading = false,
                records = records.filterNot { it.id in hidden },
                pendingDelete = pending?.let { id -> records.firstOrNull { it.id == id } },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), HistoryUiState())

    fun delete(id: Long) = deletion.request(id)

    fun undoDelete(id: Long) = deletion.undo(id)

    /** The Undo snackbar for sit [id] went away without Undo. */
    fun commitDelete(id: Long) = deletion.commitPending(id)
}
