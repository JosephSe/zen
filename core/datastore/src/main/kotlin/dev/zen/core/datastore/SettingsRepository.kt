package dev.zen.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.NightWindowSchedule
import dev.zen.core.common.SanctumFace
import dev.zen.core.common.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

interface SettingsRepository {
    val settings: Flow<ZenSettings>

    suspend fun update(transform: (ZenSettings) -> ZenSettings)

    suspend fun setBellVolumePct(volumePct: Float)

    suspend fun setAudioOutput(audioOutput: AudioOutput)

    suspend fun setVibrateWithBell(vibrate: Boolean)

    suspend fun setKeepScreenOn(keepScreenOn: Boolean)

    suspend fun setZeroPhotonVeil(zeroPhotonVeil: Boolean)

    suspend fun setDimAfterSeconds(seconds: Int)

    suspend fun setTheme(theme: ThemeMode)

    suspend fun setAutoNightAmber(autoNightAmber: Boolean)

    suspend fun setNightSafeLatched(latched: Boolean)

    suspend fun setDefaultStageBell(soundId: String)

    suspend fun setDefaultFinalBell(soundId: String)

    suspend fun setTemplatesSeeded(seeded: Boolean)

    suspend fun setShowCompletionNotification(show: Boolean)
}

@Singleton
class SettingsRepositoryImpl
@Inject
constructor(
    @param:ZenSettingsDataStore private val dataStore: DataStore<Preferences>,
) : SettingsRepository {
    override val settings: Flow<ZenSettings> =
        dataStore.data
            .catch { error ->
                if (error is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw error
                }
            }
            .map { prefs -> prefs.toZenSettings() }

    override suspend fun update(transform: (ZenSettings) -> ZenSettings) {
        dataStore.edit { prefs ->
            val updated = transform(prefs.toZenSettings()).sanitized()
            prefs[KEY_BELL_VOLUME_PCT] = updated.bellVolumePct
            prefs[KEY_AUDIO_OUTPUT] = updated.audioOutput.name
            prefs[KEY_VIBRATE_WITH_BELL] = updated.vibrateWithBell
            prefs[KEY_KEEP_SCREEN_ON] = updated.keepScreenOn
            prefs[KEY_ZERO_PHOTON_VEIL] = updated.zeroPhotonVeil
            prefs[KEY_DIM_AFTER_SECONDS] = updated.dimAfterSeconds
            prefs[KEY_THEME] = updated.theme.name
            prefs[KEY_AUTO_NIGHT_AMBER] = updated.autoNightAmber
            prefs[KEY_NIGHT_SAFE_LATCHED] = updated.nightSafeLatched
            prefs[KEY_NIGHT_WINDOW_START_MIN] = updated.nightWindowStartMinutes
            prefs[KEY_NIGHT_WINDOW_END_MIN] = updated.nightWindowEndMinutes
            if (updated.sanctumManualFace != null && updated.sanctumManualFaceExpiresAtEpochMs != null) {
                prefs[KEY_SANCTUM_MANUAL_FACE] = updated.sanctumManualFace.name
                prefs[KEY_SANCTUM_MANUAL_FACE_EXPIRES_MS] = updated.sanctumManualFaceExpiresAtEpochMs
            } else {
                prefs.remove(KEY_SANCTUM_MANUAL_FACE)
                prefs.remove(KEY_SANCTUM_MANUAL_FACE_EXPIRES_MS)
            }
            prefs[KEY_SANCTUM_LAST_FACE] = updated.sanctumLastFace.name
            updated.bridgeDraftId?.let { prefs[KEY_BRIDGE] = it } ?: prefs.remove(KEY_BRIDGE)
            prefs[KEY_RETURN_POLICY] = updated.returnPolicyJson
            prefs[KEY_CALIBRATION_FINGERPRINTS_JSON] = updated.calibrationFingerprintsJson
            prefs[KEY_DEFAULT_STAGE_BELL] = updated.defaultStageBell
            prefs[KEY_DEFAULT_FINAL_BELL] = updated.defaultFinalBell
            prefs[KEY_TEMPLATES_SEEDED] = updated.templatesSeeded
            prefs[KEY_SHOW_COMPLETION_NOTIFICATION] = updated.showCompletionNotification
            prefs[KEY_LIMINAL_VOICE_RECALL] = updated.liminalVoiceRecall
            prefs[KEY_GLYPHS] = updated.silentGlyphs
            prefs[KEY_LIMINAL_SILENCE_GATE_MINUTES] = updated.liminalSilenceGateMinutes
            prefs[KEY_LIMINAL_WRIST_GATE] = updated.liminalWristGate
            prefs[KEY_LIMINAL_WRIST_CUE] = updated.liminalWristCue
            prefs[KEY_NIGHT_CONDITIONING] = updated.nightConditioning
            prefs[KEY_CUTOFF_MINUTE] = updated.cutoffMinute
            prefs[KEY_NIGHT_PULSES] = updated.nightPulses
            prefs[KEY_CAPTURE_ONLY] = updated.captureOnly
            prefs[KEY_POST_BELL_AFTERGLOW] = updated.postBellAfterglow
            prefs[KEY_FEEL_MY_PLACE] = updated.feelMyPlace
            prefs[KEY_SINGLE_CHIME_SLOT] = updated.singleChimeSlot.coerceIn(0, 2)
            prefs[KEY_NIGHT_WINDOWS] = updated.nightWindows.coerceIn(1, 3)
            if (updated.liminalPlacement.isBlank()) prefs.remove(KEY_LIMINAL_PLACEMENT) else prefs[KEY_LIMINAL_PLACEMENT] = updated.liminalPlacement
        }
    }

    override suspend fun setBellVolumePct(volumePct: Float) {
        update { it.copy(bellVolumePct = volumePct) }
    }

    override suspend fun setAudioOutput(audioOutput: AudioOutput) {
        update { it.copy(audioOutput = audioOutput) }
    }

    override suspend fun setVibrateWithBell(vibrate: Boolean) {
        update { it.copy(vibrateWithBell = vibrate) }
    }

    override suspend fun setKeepScreenOn(keepScreenOn: Boolean) {
        update { it.copy(keepScreenOn = keepScreenOn) }
    }

    override suspend fun setZeroPhotonVeil(zeroPhotonVeil: Boolean) {
        update { it.copy(zeroPhotonVeil = zeroPhotonVeil) }
    }

    override suspend fun setDimAfterSeconds(seconds: Int) {
        update { it.copy(dimAfterSeconds = seconds) }
    }

    override suspend fun setTheme(theme: ThemeMode) {
        update { it.copy(theme = theme) }
    }

    override suspend fun setAutoNightAmber(autoNightAmber: Boolean) {
        update { it.copy(autoNightAmber = autoNightAmber) }
    }

    override suspend fun setNightSafeLatched(latched: Boolean) {
        update { it.copy(nightSafeLatched = latched) }
    }

    override suspend fun setDefaultStageBell(soundId: String) {
        update { it.copy(defaultStageBell = soundId) }
    }

    override suspend fun setDefaultFinalBell(soundId: String) {
        update { it.copy(defaultFinalBell = soundId) }
    }

    override suspend fun setTemplatesSeeded(seeded: Boolean) {
        update { it.copy(templatesSeeded = seeded) }
    }

    override suspend fun setShowCompletionNotification(show: Boolean) {
        update { it.copy(showCompletionNotification = show) }
    }

    private fun Preferences.toZenSettings(): ZenSettings {
        val defaults = ZenSettings()
        val rawAudioOutput = this[KEY_AUDIO_OUTPUT]
        val rawTheme = this[KEY_THEME]
        return ZenSettings(
            bellVolumePct =
            (this[KEY_BELL_VOLUME_PCT] ?: defaults.bellVolumePct)
                .coerceIn(MIN_BELL_VOLUME_PCT, MAX_BELL_VOLUME_PCT),
            audioOutput =
            rawAudioOutput?.let {
                runCatching { AudioOutput.valueOf(it) }.getOrDefault(defaults.audioOutput)
            } ?: defaults.audioOutput,
            vibrateWithBell = this[KEY_VIBRATE_WITH_BELL] ?: defaults.vibrateWithBell,
            keepScreenOn = this[KEY_KEEP_SCREEN_ON] ?: defaults.keepScreenOn,
            zeroPhotonVeil = this[KEY_ZERO_PHOTON_VEIL] ?: defaults.zeroPhotonVeil,
            dimAfterSeconds = (this[KEY_DIM_AFTER_SECONDS] ?: defaults.dimAfterSeconds).coerceAtLeast(0),
            theme =
            rawTheme?.let {
                runCatching { ThemeMode.valueOf(it) }.getOrDefault(defaults.theme)
            } ?: defaults.theme,
            autoNightAmber = this[KEY_AUTO_NIGHT_AMBER] ?: defaults.autoNightAmber,
            nightSafeLatched = this[KEY_NIGHT_SAFE_LATCHED] ?: defaults.nightSafeLatched,
            nightWindowStartMinutes =
            (this[KEY_NIGHT_WINDOW_START_MIN] ?: defaults.nightWindowStartMinutes)
                .coerceIn(0, NightWindowSchedule.MINUTES_PER_DAY - 1),
            nightWindowEndMinutes =
            (this[KEY_NIGHT_WINDOW_END_MIN] ?: defaults.nightWindowEndMinutes)
                .coerceIn(0, NightWindowSchedule.MINUTES_PER_DAY - 1),
            sanctumManualFace =
            this[KEY_SANCTUM_MANUAL_FACE]?.let { raw ->
                runCatching { SanctumFace.valueOf(raw) }.getOrNull()
            },
            sanctumManualFaceExpiresAtEpochMs = this[KEY_SANCTUM_MANUAL_FACE_EXPIRES_MS],
            sanctumLastFace =
            this[KEY_SANCTUM_LAST_FACE]?.let { raw ->
                runCatching { SanctumFace.valueOf(raw) }.getOrDefault(defaults.sanctumLastFace)
            } ?: defaults.sanctumLastFace,
            returnPolicyJson = this[KEY_RETURN_POLICY].orEmpty(),
            bridgeDraftId = this[KEY_BRIDGE],
            calibrationFingerprintsJson = this[KEY_CALIBRATION_FINGERPRINTS_JSON].orEmpty(),
            defaultStageBell =
            this[KEY_DEFAULT_STAGE_BELL]?.takeIf { it.isNotBlank() } ?: defaults.defaultStageBell,
            defaultFinalBell =
            this[KEY_DEFAULT_FINAL_BELL]?.takeIf { it.isNotBlank() } ?: defaults.defaultFinalBell,
            templatesSeeded = this[KEY_TEMPLATES_SEEDED] ?: defaults.templatesSeeded,
            showCompletionNotification =
            this[KEY_SHOW_COMPLETION_NOTIFICATION] ?: defaults.showCompletionNotification,
            liminalVoiceRecall = this[KEY_LIMINAL_VOICE_RECALL] ?: defaults.liminalVoiceRecall,
            silentGlyphs = this[KEY_GLYPHS] ?: false,
            liminalSilenceGateMinutes = sanitizedGate(this[KEY_LIMINAL_SILENCE_GATE_MINUTES] ?: defaults.liminalSilenceGateMinutes),
            liminalWristGate = this[KEY_LIMINAL_WRIST_GATE] ?: defaults.liminalWristGate,
            liminalWristCue = this[KEY_LIMINAL_WRIST_CUE]?.takeIf { it.isNotBlank() } ?: defaults.liminalWristCue,
            nightConditioning = this[KEY_NIGHT_CONDITIONING] ?: defaults.nightConditioning,
            cutoffMinute = this[KEY_CUTOFF_MINUTE] ?: defaults.cutoffMinute,
            nightPulses = this[KEY_NIGHT_PULSES] ?: defaults.nightPulses,
            captureOnly = this[KEY_CAPTURE_ONLY] ?: defaults.captureOnly,
            postBellAfterglow = this[KEY_POST_BELL_AFTERGLOW] ?: defaults.postBellAfterglow,
            feelMyPlace = this[KEY_FEEL_MY_PLACE] ?: defaults.feelMyPlace,
            singleChimeSlot = (this[KEY_SINGLE_CHIME_SLOT] ?: defaults.singleChimeSlot).coerceIn(0, 2),
            nightWindows = (this[KEY_NIGHT_WINDOWS] ?: defaults.nightWindows).coerceIn(1, 3),
            liminalPlacement = this[KEY_LIMINAL_PLACEMENT].orEmpty(),
        )
    }

    private fun ZenSettings.sanitized(): ZenSettings = copy(
        bellVolumePct = bellVolumePct.coerceIn(MIN_BELL_VOLUME_PCT, MAX_BELL_VOLUME_PCT),
        dimAfterSeconds = dimAfterSeconds.coerceAtLeast(0),
        nightWindowStartMinutes = nightWindowStartMinutes.coerceIn(0, NightWindowSchedule.MINUTES_PER_DAY - 1),
        nightWindowEndMinutes = nightWindowEndMinutes.coerceIn(0, NightWindowSchedule.MINUTES_PER_DAY - 1),
        defaultStageBell = defaultStageBell.ifBlank { "bowl_soft" },
        defaultFinalBell = defaultFinalBell.ifBlank { "gong_temple" },
        liminalSilenceGateMinutes = sanitizedGate(liminalSilenceGateMinutes),
    )

    /** `0` (protocol default) or a gate within `3 h..7 h`; anything else falls back to `0`. */
    private fun sanitizedGate(minutes: Int): Int = if (minutes in MIN_SILENCE_GATE_MINUTES..MAX_SILENCE_GATE_MINUTES) minutes else 0

    internal companion object {
        const val MIN_BELL_VOLUME_PCT = 0.1f
        const val MAX_BELL_VOLUME_PCT = 100f
        const val MIN_SILENCE_GATE_MINUTES = 180
        const val MAX_SILENCE_GATE_MINUTES = 420

        val KEY_BELL_VOLUME_PCT = floatPreferencesKey("bell_volume_pct")
        val KEY_AUDIO_OUTPUT = stringPreferencesKey("audio_output")
        val KEY_VIBRATE_WITH_BELL = booleanPreferencesKey("vibrate_with_bell")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val KEY_ZERO_PHOTON_VEIL = booleanPreferencesKey("zero_photon_veil")
        val KEY_DIM_AFTER_SECONDS = intPreferencesKey("dim_after_seconds")
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_AUTO_NIGHT_AMBER = booleanPreferencesKey("auto_night_amber")
        val KEY_NIGHT_SAFE_LATCHED = booleanPreferencesKey("night_safe_latched")
        val KEY_NIGHT_WINDOW_START_MIN = intPreferencesKey("night_window_start_minutes")
        val KEY_NIGHT_WINDOW_END_MIN = intPreferencesKey("night_window_end_minutes")
        val KEY_SANCTUM_MANUAL_FACE = stringPreferencesKey("sanctum_manual_face")
        val KEY_SANCTUM_MANUAL_FACE_EXPIRES_MS = longPreferencesKey("sanctum_manual_face_expires_ms")
        val KEY_SANCTUM_LAST_FACE = stringPreferencesKey("sanctum_last_face")
        val KEY_RETURN_POLICY = stringPreferencesKey("wbtb_return_policy")
        val KEY_GLYPHS = booleanPreferencesKey("silent_glyphs")
        val KEY_BRIDGE = stringPreferencesKey("bridge_draft_id")
        val KEY_CALIBRATION_FINGERPRINTS_JSON = stringPreferencesKey("calibration_fingerprints_json")
        val KEY_DEFAULT_STAGE_BELL = stringPreferencesKey("default_stage_bell")
        val KEY_DEFAULT_FINAL_BELL = stringPreferencesKey("default_final_bell")
        val KEY_TEMPLATES_SEEDED = booleanPreferencesKey("templates_seeded")
        val KEY_SHOW_COMPLETION_NOTIFICATION = booleanPreferencesKey("show_completion_notification")
        val KEY_LIMINAL_VOICE_RECALL = booleanPreferencesKey("liminal_voice_recall")
        val KEY_LIMINAL_SILENCE_GATE_MINUTES = intPreferencesKey("liminal_silence_gate_minutes")
        val KEY_LIMINAL_WRIST_GATE = booleanPreferencesKey("liminal_wrist_gate")
        val KEY_LIMINAL_WRIST_CUE = stringPreferencesKey("liminal_wrist_cue")
        val KEY_NIGHT_CONDITIONING = booleanPreferencesKey("night_conditioning")
        val KEY_CUTOFF_MINUTE = intPreferencesKey("cutoff_minute")
        val KEY_NIGHT_PULSES = intPreferencesKey("night_pulses")
        val KEY_CAPTURE_ONLY = booleanPreferencesKey("capture_only")
        val KEY_POST_BELL_AFTERGLOW = booleanPreferencesKey("post_bell_afterglow")
        val KEY_FEEL_MY_PLACE = booleanPreferencesKey("feel_my_place")
        val KEY_SINGLE_CHIME_SLOT = intPreferencesKey("single_chime_slot")
        val KEY_NIGHT_WINDOWS = intPreferencesKey("night_windows")
        val KEY_LIMINAL_PLACEMENT = stringPreferencesKey("liminal_placement")
    }
}
