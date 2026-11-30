package dev.zen.feature.liminal.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.domain.NightRecord
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class NightHistoryUiState(
    val loading: Boolean = true,
    /** Newest first. */
    val nights: List<NightRecord> = emptyList(),
) {
    val nightCount: Int get() = nights.size
    val bookmarkCount: Int get() = nights.sumOf { it.bookmarksCount }
}

@HiltViewModel
class NightHistoryViewModel
@Inject
constructor(
    history: NightHistoryRepository,
) : ViewModel() {
    val uiState: StateFlow<NightHistoryUiState> =
        history
            .observeNights()
            .map { NightHistoryUiState(loading = false, nights = it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), NightHistoryUiState())
}
