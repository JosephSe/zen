package dev.zen.feature.sequences.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.Clock
import dev.zen.feature.sequences.data.SessionHistoryRepository
import dev.zen.feature.sequences.domain.SessionRecord
import dev.zen.feature.sequences.domain.toRecord
import dev.zen.feature.sequences.session.SessionController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SessionSummaryUiState(
    val loading: Boolean = true,
    /** `null` once loaded means there is nothing to summarize (the screen just offers Done). */
    val record: SessionRecord? = null,
)

/**
 * Summary of the sit that just ended. Reads the finished runtime the controller still holds; after
 * process death it falls back to the newest `session_log` row.
 */
@HiltViewModel
class SessionSummaryViewModel
@Inject
constructor(
    private val controller: SessionController,
    private val history: SessionHistoryRepository,
    clock: Clock,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SessionSummaryUiState())
    val uiState: StateFlow<SessionSummaryUiState> = _uiState.asStateFlow()

    init {
        val finished = controller.session.value?.runtime?.takeIf { it.isFinished }
        if (finished != null) {
            _uiState.value = SessionSummaryUiState(loading = false, record = finished.toRecord(clock.currentTimeMillis()))
        } else {
            viewModelScope.launch {
                _uiState.value = SessionSummaryUiState(loading = false, record = history.latest())
            }
        }
    }

    /** Releases the finished session so Home and the next start see an idle controller. */
    fun dismiss() = controller.dismissFinished()
}
