package dev.zen.feature.liminal.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.domain.AcousticProfile
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiminalHomeUiState(
    val loading: Boolean = true,
    val profiles: List<AcousticProfile> = emptyList(),
)

@HiltViewModel
class LiminalHomeViewModel
@Inject
constructor(
    private val profiles: AcousticProfileRepository,
) : ViewModel() {
    val uiState: StateFlow<LiminalHomeUiState> =
        profiles
            .observeProfiles()
            .map { LiminalHomeUiState(loading = false, profiles = it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), LiminalHomeUiState())

    /** Inserts a profile with default levels, then hands its ID to [onCreated] (to open the editor). */
    fun createProfile(name: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch { onCreated(profiles.create(name)) }
    }
}
