package dev.zen.feature.liminal.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.session.LiminalController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiminalHomeUiState(
    val loading: Boolean = true,
    val profiles: List<AcousticProfile> = emptyList(),
    /** A night is running (not just finished): Home offers to return to it instead of planning one. */
    val nightRunning: Boolean = false,
)

@HiltViewModel
class LiminalHomeViewModel
@Inject
constructor(
    private val profiles: AcousticProfileRepository,
    controller: LiminalController,
) : ViewModel() {
    val uiState: StateFlow<LiminalHomeUiState> =
        combine(profiles.observeProfiles(), controller.night) { list, night ->
            LiminalHomeUiState(loading = false, profiles = list, nightRunning = night?.runtime?.isFinished == false)
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), LiminalHomeUiState())

    /** Inserts a profile with default levels, then hands its ID to [onCreated] (to open the editor). */
    fun createProfile(name: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch { onCreated(profiles.create(name)) }
    }
}
