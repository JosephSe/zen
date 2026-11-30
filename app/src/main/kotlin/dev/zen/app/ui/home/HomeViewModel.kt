package dev.zen.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HomeUiState(
    val activePractice: ActivePracticeType = ActivePracticeType.NONE,
)

@HiltViewModel
class HomeViewModel
@Inject
constructor(
    activePracticeCoordinator: ActivePracticeCoordinator,
) : ViewModel() {
    val uiState: StateFlow<HomeUiState> =
        activePracticeCoordinator.activePractice
            .map { activePractice -> HomeUiState(activePractice = activePractice) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = HomeUiState(activePractice = activePracticeCoordinator.activePractice.value),
            )
}
