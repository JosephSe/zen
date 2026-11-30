package dev.zen.app

import com.google.common.truth.Truth.assertThat
import dev.zen.app.ui.settings.SettingsViewModel
import dev.zen.core.audio.BellCatalog
import dev.zen.core.common.AudioOutput
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val settings = FakeSettingsRepository(ZenSettings(bellVolumePct = 80f, audioOutput = AudioOutput.ALARM, vibrateWithBell = true))
    private val bellPlayer = FakeBellPlayer()
    private val reliabilityChecker = FakeReliabilityChecker()

    @Test
    fun volumePreview_ringsOneSoftBowlStrikeAtTheSliderValue() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = SettingsViewModel(settings, bellPlayer, reliabilityChecker)

        viewModel.onBellVolumeChanged(12f)
        viewModel.onBellVolumePreview()
        advanceUntilIdle()

        val (cue, playback) = bellPlayer.played.single()
        assertThat(cue.soundId).isEqualTo(BellCatalog.BOWL_SOFT)
        assertThat(cue.strikes).isEqualTo(1)
        assertThat(playback.volumePct).isEqualTo(12f)
        assertThat(playback.output).isEqualTo(AudioOutput.ALARM)
        assertThat(playback.vibrateWithBell).isFalse()
        assertThat(settings.current.bellVolumePct).isEqualTo(12f)
    }

    @Test
    fun mutedWarning_tracksTheSelectedStream() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = SettingsViewModel(settings, bellPlayer, reliabilityChecker)
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isOutputMuted).isFalse()

        bellPlayer.mutedOutputs.value = setOf(AudioOutput.ALARM)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isOutputMuted).isTrue()

        viewModel.onAudioOutputChanged(AudioOutput.MEDIA)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isOutputMuted).isFalse()
    }

    @Test
    fun reliability_isCheckedOnRefresh() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = SettingsViewModel(settings, bellPlayer, reliabilityChecker)
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.reliability).isNull()

        reliabilityChecker.status = reliabilityChecker.status.copy(ignoringBatteryOptimizations = false)
        viewModel.refreshReliability()
        advanceUntilIdle()

        val reliability = viewModel.uiState.value.reliability
        assertThat(reliability?.ignoringBatteryOptimizations).isFalse()
        assertThat(reliability?.allGood).isFalse()
    }
}
