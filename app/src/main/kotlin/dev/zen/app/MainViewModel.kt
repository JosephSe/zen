package dev.zen.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.ThemeMode
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.designsystem.theme.isNightAmberWindow
import dev.zen.core.designsystem.theme.releasedDaytimeSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime
import javax.inject.Inject

@HiltViewModel
class MainViewModel internal constructor(
    private val settingsRepository: SettingsRepository,
    private val localTimeProvider: () -> LocalTime,
    private val activePracticeCoordinator: ActivePracticeCoordinator?,
) : ViewModel() {
    internal constructor(
        settingsRepository: SettingsRepository,
        localTimeProvider: () -> LocalTime,
    ) : this(settingsRepository, localTimeProvider, null)

    @Inject
    constructor(
        settingsRepository: SettingsRepository,
        activePracticeCoordinator: ActivePracticeCoordinator,
    ) : this(settingsRepository, { LocalTime.now() }, activePracticeCoordinator)

    private val _isLoaded = MutableStateFlow(false)

    /** `false` until the first persisted [ZenSettings] emission arrives, keeping startup frames pure `#000000`. */
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    val settings: StateFlow<ZenSettings> =
        settingsRepository.settings
            .onEach { _isLoaded.value = true }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = ZenSettings(),
            )

    val activePractice: StateFlow<ActivePracticeType> =
        activePracticeCoordinator?.activePractice
            ?: MutableStateFlow(ActivePracticeType.NONE).asStateFlow()

    /** The theme to go back to when Night Amber or the Night-safe latch is switched off. */
    private var lastNonAmberTheme: ThemeMode = ThemeMode.CALM_DARK

    init {
        if (activePracticeCoordinator != null) {
            viewModelScope.launch {
                activePracticeCoordinator.activePractice.collectLatest { practice ->
                    // Plan 0004 §1.2, §2.2, U1.2: an active Liminal night latches Night-safe light durably
                    // across 07:00, restarts, and night completion until explicit "Use daytime light".
                    if (practice == ActivePracticeType.LIMINAL) {
                        settingsRepository.setNightSafeLatched(true)
                    }
                }
            }
        }
    }

    /**
     * Quick top-bar toggle for 590 nm Night Amber mode. By day it only moves the theme, so Auto Night
     * Amber stays on; switching it off inside the 21:00-07:00 window also turns Auto off, or it would
     * come straight back. Turning Night Amber off also releases any active Night-safe latch.
     */
    fun toggleNightAmber(currentlyNightAmber: Boolean) {
        viewModelScope.launch {
            settingsRepository.update { current ->
                if (current.theme != ThemeMode.NIGHT_AMBER) lastNonAmberTheme = current.theme
                if (currentlyNightAmber) {
                    val disableAuto = current.autoNightAmber && isNightAmberWindow(localTimeProvider(), current.nightWindowSchedule)
                    current.copy(
                        theme = if (current.theme == ThemeMode.NIGHT_AMBER) lastNonAmberTheme else current.theme,
                        autoNightAmber = if (disableAuto) false else current.autoNightAmber,
                        nightSafeLatched = false,
                    )
                } else {
                    current.copy(theme = ThemeMode.NIGHT_AMBER)
                }
            }
        }
    }

    /** Explicitly latches closed Night-safe light across restarts and clock ticks. */
    fun latchNightSafe() {
        viewModelScope.launch {
            settingsRepository.update { current ->
                if (current.theme != ThemeMode.NIGHT_AMBER) lastNonAmberTheme = current.theme
                current.copy(nightSafeLatched = true)
            }
        }
    }

    /**
     * Explicit "Use daytime light" release (plan 0004 §2.2, U1.2): clears the durable Night-safe latch
     * and restores the owner's non-amber theme preference.
     */
    fun releaseNightSafeLatch() {
        viewModelScope.launch {
            settingsRepository.update { current ->
                if (current.theme != ThemeMode.NIGHT_AMBER) lastNonAmberTheme = current.theme
                val (theme, auto) =
                    releasedDaytimeSettings(
                        theme = current.theme,
                        autoNightAmber = current.autoNightAmber,
                        schedule = current.nightWindowSchedule,
                        now = localTimeProvider(),
                        restoredTheme = lastNonAmberTheme,
                    )
                current.copy(theme = theme, autoNightAmber = auto, nightSafeLatched = false)
            }
        }
    }
}
