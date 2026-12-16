package dev.zen.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaults_matchPlan0001Specification() = runTest {
        val file = tempFolder.newFile("zen_settings.preferences_pb")
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { file },
            )
        val repo = SettingsRepositoryImpl(dataStore)

        val defaults = repo.settings.first()
        assertThat(defaults.bellVolumePct).isEqualTo(80f)
        assertThat(defaults.audioOutput).isEqualTo(AudioOutput.ALARM)
        assertThat(defaults.vibrateWithBell).isFalse()
        assertThat(defaults.keepScreenOn).isTrue()
        assertThat(defaults.zeroPhotonVeil).isTrue()
        assertThat(defaults.dimAfterSeconds).isEqualTo(10)
        assertThat(defaults.theme).isEqualTo(ThemeMode.CALM_DARK)
        assertThat(defaults.autoNightAmber).isTrue()
        assertThat(defaults.nightSafeLatched).isFalse()
        assertThat(defaults.defaultStageBell).isEqualTo("bowl_soft")
        assertThat(defaults.defaultFinalBell).isEqualTo("gong_temple")
        assertThat(defaults.templatesSeeded).isFalse()
        assertThat(defaults.showCompletionNotification).isTrue()
        assertThat(defaults.liminalVoiceRecall).isFalse()
        assertThat(defaults.liminalSilenceGateMinutes).isEqualTo(0)
        assertThat(defaults.liminalWristGate).isFalse()
        assertThat(defaults.liminalWristCue).isEqualTo("OFF")
    }

    @Test
    fun updatesPersistAcrossRepositoryReCreation_andClampBounds() {
        val file = tempFolder.newFile("zen_settings_persist.preferences_pb")

        runTest {
            val ds1 =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { file },
                )
            val repo1 = SettingsRepositoryImpl(ds1)
            repo1.setBellVolumePct(0.0f)
            repo1.setDimAfterSeconds(-5)
            repo1.setTheme(ThemeMode.NIGHT_AMBER)
            repo1.setAutoNightAmber(false)
            repo1.setNightSafeLatched(true)
            repo1.setAudioOutput(AudioOutput.MEDIA)
            repo1.setVibrateWithBell(true)
            repo1.setKeepScreenOn(false)
            repo1.setZeroPhotonVeil(false)
            repo1.setDefaultStageBell("chime_wood")
            repo1.setDefaultFinalBell("bowl_bright")
            repo1.setTemplatesSeeded(true)
            repo1.setShowCompletionNotification(false)
            repo1.update { it.copy(liminalVoiceRecall = true, liminalSilenceGateMinutes = 295, liminalWristGate = true, liminalWristCue = "WRIST_ONLY") }
        }

        runTest {
            val ds2 =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { file },
                )
            val repo2 = SettingsRepositoryImpl(ds2)

            repo2.settings.test {
                val restored = awaitItem()
                assertThat(restored.bellVolumePct).isEqualTo(0.1f)
                assertThat(restored.dimAfterSeconds).isEqualTo(0)
                assertThat(restored.theme).isEqualTo(ThemeMode.NIGHT_AMBER)
                assertThat(restored.autoNightAmber).isFalse()
                assertThat(restored.nightSafeLatched).isTrue()
                assertThat(restored.audioOutput).isEqualTo(AudioOutput.MEDIA)
                assertThat(restored.vibrateWithBell).isTrue()
                assertThat(restored.keepScreenOn).isFalse()
                assertThat(restored.zeroPhotonVeil).isFalse()
                assertThat(restored.defaultStageBell).isEqualTo("chime_wood")
                assertThat(restored.defaultFinalBell).isEqualTo("bowl_bright")
                assertThat(restored.templatesSeeded).isTrue()
                assertThat(restored.showCompletionNotification).isFalse()
                assertThat(restored.liminalVoiceRecall).isTrue()
                assertThat(restored.liminalSilenceGateMinutes).isEqualTo(295)
                assertThat(restored.liminalWristGate).isTrue()
                assertThat(restored.liminalWristCue).isEqualTo("WRIST_ONLY")
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun unknownEnumStrings_fallBackToDefaults() = runTest {
        val file = tempFolder.newFile("zen_settings_enums.preferences_pb")
        val ds: DataStore<Preferences> =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { file },
            )
        ds.edit { prefs ->
            prefs[stringPreferencesKey("theme")] = "OBSOLETE_THEME"
            prefs[stringPreferencesKey("audio_output")] = "UNKNOWN_STREAM"
        }

        val repo = SettingsRepositoryImpl(ds)
        val loaded = repo.settings.first()
        assertThat(loaded.theme).isEqualTo(ThemeMode.CALM_DARK)
        assertThat(loaded.audioOutput).isEqualTo(AudioOutput.ALARM)
    }

    @Test
    fun silenceGateOutsideThreeToSevenHours_fallsBackToTheDefault() = runTest {
        val ds =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { tempFolder.newFile("zen_settings_gate.preferences_pb") },
            )
        val repo = SettingsRepositoryImpl(ds)
        repo.update { it.copy(liminalSilenceGateMinutes = 60) }
        assertThat(repo.settings.first().liminalSilenceGateMinutes).isEqualTo(0)
        repo.update { it.copy(liminalSilenceGateMinutes = 420) }
        assertThat(repo.settings.first().liminalSilenceGateMinutes).isEqualTo(420)
    }

    @Test
    fun sanctumFaceAndNightWindowPersist_andClearManualFaceWhenNull() = runTest {
        val ds =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { tempFolder.newFile("zen_settings_sanctum.preferences_pb") },
            )
        val repo = SettingsRepositoryImpl(ds)

        repo.update {
            it.copy(
                nightWindowStartMinutes = 22 * 60 + 30,
                nightWindowEndMinutes = 6 * 60 + 15,
                sanctumManualFace = dev.zen.core.common.SanctumFace.TONIGHT,
                sanctumManualFaceExpiresAtEpochMs = 1_765_000_000_000L,
                sanctumLastFace = dev.zen.core.common.SanctumFace.TONIGHT,
                bridgeDraftId = "sit-token",
                calibrationFingerprintsJson = """{"1":{"routeId":"speaker"}}""",
            )
        }

        val saved = repo.settings.first()
        assertThat(saved.nightWindowStartMinutes).isEqualTo(22 * 60 + 30)
        assertThat(saved.nightWindowEndMinutes).isEqualTo(6 * 60 + 15)
        assertThat(saved.sanctumManualFace).isEqualTo(dev.zen.core.common.SanctumFace.TONIGHT)
        assertThat(saved.sanctumManualFaceExpiresAtEpochMs).isEqualTo(1_765_000_000_000L)
        assertThat(saved.sanctumLastFace).isEqualTo(dev.zen.core.common.SanctumFace.TONIGHT)
        assertThat(saved.bridgeDraftId).isEqualTo("sit-token")
        assertThat(saved.calibrationFingerprintsJson).contains("speaker")

        repo.update { it.copy(bridgeDraftId = null, sanctumManualFace = null, sanctumManualFaceExpiresAtEpochMs = null) }
        val cleared = repo.settings.first()
        assertThat(cleared.bridgeDraftId).isNull()
        assertThat(cleared.sanctumManualFace).isNull()
        assertThat(cleared.sanctumManualFaceExpiresAtEpochMs).isNull()
    }
}
