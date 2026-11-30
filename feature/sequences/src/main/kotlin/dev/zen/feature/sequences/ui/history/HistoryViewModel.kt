package dev.zen.feature.sequences.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.feature.sequences.data.SessionHistoryRepository
import dev.zen.feature.sequences.domain.SessionRecord
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HistoryUiState(
    val loading: Boolean = true,
    /** Newest first (`session_log` order). */
    val records: List<SessionRecord> = emptyList(),
) {
    val sitCount: Int get() = records.size
    val totalMeditatedMs: Long get() = records.sumOf { it.meditatedMs }
}

@HiltViewModel
class HistoryViewModel
@Inject
constructor(
    history: SessionHistoryRepository,
) : ViewModel() {
    val uiState: StateFlow<HistoryUiState> =
        history
            .observeHistory()
            .map { HistoryUiState(loading = false, records = it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), HistoryUiState())
}
