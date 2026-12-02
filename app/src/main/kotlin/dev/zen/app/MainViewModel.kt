package dev.zen.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.ThemeMode
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel
@Inject
constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val settings: StateFlow<ZenSettings> =
        settingsRepository.settings.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ZenSettings(),
        )

    /** Quick top-bar toggle for 590 nm Night Amber mode. */
    fun toggleNightAmber(currentlyNightAmber: Boolean) {
        viewModelScope.launch {
            if (currentlyNightAmber) {
                settingsRepository.setTheme(ThemeMode.CALM_DARK)
                settingsRepository.setAutoNightAmber(false)
            } else {
                settingsRepository.setTheme(ThemeMode.NIGHT_AMBER)
            }
        }
    }
}
