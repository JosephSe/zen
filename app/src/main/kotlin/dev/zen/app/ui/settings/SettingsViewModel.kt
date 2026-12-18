package dev.zen.app.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.audio.BellCatalog
import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlayer
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.ThemeMode
import dev.zen.core.database.ZenDatabase
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.datastore.toBellPlayback
import dev.zen.core.designsystem.theme.isNightAmberWindow
import dev.zen.core.scheduling.BackgroundReliability
import dev.zen.core.scheduling.BackgroundReliabilityChecker
import dev.zen.core.scheduling.ReliabilityFix
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime
import javax.inject.Inject

data class SettingsUiState(
    val settings: ZenSettings = ZenSettings(),
    val isLoaded: Boolean = false,
    /** The selected bell stream is at volume 0. */
    val isOutputMuted: Boolean = false,
    /** `null` until first checked (on screen resume). */
    val reliability: BackgroundReliability? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel
@Inject
constructor(
    private val settingsRepository: SettingsRepository,
    private val bellPlayer: BellPlayer,
    private val reliabilityChecker: BackgroundReliabilityChecker,
    private val database: ZenDatabase? = null,
    @param:ApplicationContext private val appContext: Context? = null,
) : ViewModel() {
    private val reliability = MutableStateFlow<BackgroundReliability?>(null)

    /** Latest slider value, so the release preview never races the DataStore write. */
    private var pendingVolumePct: Float? = null

    val uiState: StateFlow<SettingsUiState> =
        settingsRepository.settings
            .flatMapLatest { settings ->
                bellPlayer.outputMuted(settings.audioOutput).map { muted ->
                    SettingsUiState(settings = settings, isLoaded = true, isOutputMuted = muted)
                }
            }.combine(reliability) { state, status -> state.copy(reliability = status) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = SettingsUiState(),
            )

    /** Re-reads exact-alarm, battery and notification status (call on every screen resume). */
    fun refreshReliability() {
        reliability.value = reliabilityChecker.check()
    }

    fun fixIntent(fix: ReliabilityFix): Intent = reliabilityChecker.fixIntent(fix)

    fun exportCapsule(passphrase: CharArray, destination: Uri, onResult: (String) -> Unit) {
        val archive = archive()
        if (archive == null) {
            onResult("Archive is unavailable.")
            return
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val message = runCatching {
                archive.export(passphrase, destination)
                "Sealed."
            }
                .getOrElse { "Could not seal the archive." }
            passphrase.fill('\u0000')
            onResult(message)
        }
    }

    fun importCapsule(passphrase: CharArray, source: Uri, onResult: (String) -> Unit) {
        val archive = archive()
        if (archive == null) {
            onResult("Archive is unavailable.")
            return
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val restored = runCatching {
                archive.restore(passphrase, source)
                true
            }.getOrElse { false }
            if (!restored && !archive.requiresRelaunch) {
                onResult("The archive was not applied. Nothing live was replaced.")
            } else if (!restored) {
                onResult("The archive was not applied. Zen will reopen the previous copy.")
                archive.reopen()
            } else {
                onResult("Restored. Zen will reopen.")
                archive.reopen()
            }
        }
    }

    private fun archive(): CapsuleArchive? {
        val db = database ?: return null
        val context = appContext ?: return null
        return CapsuleArchive(context, db)
    }

    fun onThemeSelected(
        theme: ThemeMode,
        now: LocalTime = LocalTime.now(),
    ) {
        viewModelScope.launch {
            if (theme == ThemeMode.NIGHT_AMBER) {
                settingsRepository.setTheme(theme)
            } else {
                settingsRepository.update { current ->
                    val disableAuto = current.autoNightAmber && isNightAmberWindow(now, current.nightWindowSchedule)
                    current.copy(
                        theme = theme,
                        autoNightAmber = if (disableAuto) false else current.autoNightAmber,
                        nightSafeLatched = false,
                    )
                }
            }
        }
    }

    fun onAutoNightAmberChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoNightAmber(enabled)
        }
    }

    fun onLatchNightSafe() {
        viewModelScope.launch {
            settingsRepository.setNightSafeLatched(true)
        }
    }

    /** Explicit "Use daytime light" release (plan 0004 §2.2, U1.2). */
    fun onReleaseNightSafeLatch(now: LocalTime = LocalTime.now()) {
        viewModelScope.launch {
            settingsRepository.update { current ->
                val disableAuto = current.autoNightAmber && isNightAmberWindow(now, current.nightWindowSchedule)
                current.copy(
                    theme = if (current.theme == ThemeMode.NIGHT_AMBER) ThemeMode.CALM_DARK else current.theme,
                    autoNightAmber = if (disableAuto) false else current.autoNightAmber,
                    nightSafeLatched = false,
                )
            }
        }
    }

    /** Updates the editable circadian night window for shift-work schedules (plan 0004 §2.2, U2.1). */
    fun onNightWindowChanged(startMinutes: Int, endMinutes: Int) {
        viewModelScope.launch {
            settingsRepository.update { current ->
                current.copy(
                    nightWindowStartMinutes = startMinutes,
                    nightWindowEndMinutes = endMinutes,
                )
            }
        }
    }

    fun onBellVolumeChanged(volumePct: Float) {
        pendingVolumePct = volumePct
        viewModelScope.launch {
            settingsRepository.setBellVolumePct(volumePct)
        }
    }

    /** Rings one soft-bowl strike at the chosen volume when the slider is released. */
    fun onBellVolumePreview() {
        viewModelScope.launch {
            val playback = settingsRepository.settings.first().toBellPlayback()
            val volumePct = pendingVolumePct ?: playback.volumePct
            bellPlayer.launch(BellCue(BellCatalog.BOWL_SOFT), playback.copy(volumePct = volumePct, vibrateWithBell = false))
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

    fun onPostBellAfterglowChanged(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.update { it.copy(postBellAfterglow = enabled) } }
    }

    fun onFeelMyPlaceChanged(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.update { it.copy(feelMyPlace = enabled) } }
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
