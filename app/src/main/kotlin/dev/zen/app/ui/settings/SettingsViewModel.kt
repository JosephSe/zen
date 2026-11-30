package dev.zen.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.ThemeMode
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: ZenSettings = ZenSettings(),
    val isLoaded: Boolean = false,
)

@HiltViewModel
class SettingsViewModel
@Inject
constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val uiState: StateFlow<SettingsUiState> =
        settingsRepository.settings
            .map { settings -> SettingsUiState(settings = settings, isLoaded = true) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = SettingsUiState(),
            )

    fun onThemeSelected(theme: ThemeMode) {
        viewModelScope.launch {
            settingsRepository.setTheme(theme)
        }
    }

    fun onAutoNightAmberChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoNightAmber(enabled)
        }
    }

    fun onBellVolumeChanged(volumePct: Float) {
        viewModelScope.launch {
            settingsRepository.setBellVolumePct(volumePct)
        }
    }

    fun onAudioOutputChanged(output: AudioOutput) {
        viewModelScope.launch {
            settingsRepository.setAudioOutput(output)
        }
    }

    fun onVibrateWithBellChanged(vibrate: Boolean) {
        viewModelScope.launch {
            settingsRepository.setVibrateWithBell(vibrate)
        }
    }

    fun onKeepScreenOnChanged(keepScreenOn: Boolean) {
        viewModelScope.launch {
            settingsRepository.setKeepScreenOn(keepScreenOn)
        }
    }

    fun onZeroPhotonVeilChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setZeroPhotonVeil(enabled)
        }
    }

    fun onDimAfterSecondsChanged(seconds: Int) {
        viewModelScope.launch {
            settingsRepository.setDimAfterSeconds(seconds)
        }
    }

    fun onShowCompletionNotificationChanged(show: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowCompletionNotification(show)
        }
    }
}
