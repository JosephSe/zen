package dev.zen.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.ThemeMode
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.designsystem.theme.isNightAmberWindow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime
import javax.inject.Inject

@HiltViewModel
class MainViewModel internal constructor(
    private val settingsRepository: SettingsRepository,
    private val localTimeProvider: () -> LocalTime,
) : ViewModel() {
    @Inject
    constructor(settingsRepository: SettingsRepository) : this(settingsRepository, { LocalTime.now() })

    val settings: StateFlow<ZenSettings> =
        settingsRepository.settings.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ZenSettings(),
        )

    /** The theme to go back to when Night Amber is switched off from the top bar. */
    private var lastNonAmberTheme: ThemeMode = ThemeMode.CALM_DARK

    /**
     * Quick top-bar toggle for 590 nm Night Amber mode. By day it only moves the theme, so Auto Night
     * Amber stays on; switching it off inside the 21:00-07:00 window also turns Auto off, or it would
     * come straight back.
     */
    fun toggleNightAmber(currentlyNightAmber: Boolean) {
        viewModelScope.launch {
            settingsRepository.update { current ->
                if (current.theme != ThemeMode.NIGHT_AMBER) lastNonAmberTheme = current.theme
                if (currentlyNightAmber) {
                    val disableAuto = current.autoNightAmber && isNightAmberWindow(localTimeProvider())
                    current.copy(
                        theme = if (current.theme == ThemeMode.NIGHT_AMBER) lastNonAmberTheme else current.theme,
                        autoNightAmber = if (disableAuto) false else current.autoNightAmber,
                    )
                } else {
                    current.copy(theme = ThemeMode.NIGHT_AMBER)
                }
            }
        }
    }
}
