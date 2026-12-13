package dev.zen.core.testing

import dev.zen.core.common.AudioOutput
import dev.zen.core.common.ThemeMode
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakeSettingsRepository(
    initial: ZenSettings = ZenSettings(),
) : SettingsRepository {
    private val state = MutableStateFlow(initial)
    override val settings: StateFlow<ZenSettings> = state.asStateFlow()

    val current: ZenSettings get() = state.value

    override suspend fun update(transform: (ZenSettings) -> ZenSettings) {
        state.update(transform)
    }

    override suspend fun setBellVolumePct(volumePct: Float) = update { it.copy(bellVolumePct = volumePct) }

    override suspend fun setAudioOutput(audioOutput: AudioOutput) = update { it.copy(audioOutput = audioOutput) }

    override suspend fun setVibrateWithBell(vibrate: Boolean) = update { it.copy(vibrateWithBell = vibrate) }

    override suspend fun setKeepScreenOn(keepScreenOn: Boolean) = update { it.copy(keepScreenOn = keepScreenOn) }

    override suspend fun setZeroPhotonVeil(zeroPhotonVeil: Boolean) = update { it.copy(zeroPhotonVeil = zeroPhotonVeil) }

    override suspend fun setDimAfterSeconds(seconds: Int) = update { it.copy(dimAfterSeconds = seconds) }

    override suspend fun setTheme(theme: ThemeMode) = update { it.copy(theme = theme) }

    override suspend fun setAutoNightAmber(autoNightAmber: Boolean) = update { it.copy(autoNightAmber = autoNightAmber) }

    override suspend fun setNightSafeLatched(latched: Boolean) = update { it.copy(nightSafeLatched = latched) }

    override suspend fun setDefaultStageBell(soundId: String) = update { it.copy(defaultStageBell = soundId) }

    override suspend fun setDefaultFinalBell(soundId: String) = update { it.copy(defaultFinalBell = soundId) }

    override suspend fun setTemplatesSeeded(seeded: Boolean) = update { it.copy(templatesSeeded = seeded) }

    override suspend fun setShowCompletionNotification(show: Boolean) = update { it.copy(showCompletionNotification = show) }
}
