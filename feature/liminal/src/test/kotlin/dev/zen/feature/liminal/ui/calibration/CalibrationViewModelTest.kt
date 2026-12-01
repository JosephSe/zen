package dev.zen.feature.liminal.ui.calibration

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.StreamStep
import dev.zen.core.common.AudioOutput
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.FakeStreamVolumes
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.testing.FakeAcousticProfileRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalibrationViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val repo =
        FakeAcousticProfileRepository(
            listOf(AcousticProfile(id = 1L, name = "Pillow", totemSoundId = "totem_crystal_drop", cueBoostDb = 2f, calibratedStreamStep = 1)),
        )
    private val bells = FakeBellPlayer()
    private val haptics = FakeHapticCuePlayer()
    private val streams = FakeStreamVolumes()

    private fun TestScope.viewModel(): CalibrationViewModel {
        val vm =
            CalibrationViewModel(
                savedStateHandle = SavedStateHandle(mapOf(CalibrationViewModel.ARG_PROFILE_ID to 1L)),
                profiles = repo,
                audition = TotemAudition(bells),
                streamVolumes = streams,
                haptics = haptics,
            )
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    private val phase get() = lastVm.uiState.value.phase
    private lateinit var lastVm: CalibrationViewModel

    @Test
    fun ladder_waitsThreeSecondsThenPulsesEvery2800MsRising3Db() = runTest(mainDispatcherRule.testDispatcher) {
        lastVm = viewModel()
        lastVm.start()
        runCurrent()
        assertThat(phase).isEqualTo(CalibrationPhase.LeadIn)
        assertThat(bells.played).isEmpty()

        advanceTimeBy(2_999L)
        assertThat(bells.played).isEmpty()
        advanceTimeBy(2L)
        assertThat(phase).isEqualTo(CalibrationPhase.Playing(0, -54f))
        assertThat(bells.played).hasSize(1)

        val (cue, settings) = bells.played.single()
        assertThat(cue.soundId).isEqualTo("totem_crystal_drop")
        assertThat(cue.strikes).isEqualTo(1)
        assertThat(settings.volumePct).isEqualTo(100f)
        assertThat(settings.attenuationDb).isEqualTo(-54f)
        assertThat(settings.output).isEqualTo(AudioOutput.ALARM)

        advanceTimeBy(2_800L)
        assertThat(phase).isEqualTo(CalibrationPhase.Playing(1, -51f))
        advanceTimeBy(2_800L * 2)
        assertThat(bells.played.map { it.second.attenuationDb }).containsExactly(-54f, -51f, -48f, -45f).inOrder()
    }

    @Test
    fun tap_capturesTheCurrentPulseStopsPlaybackAndTicks() = runTest(mainDispatcherRule.testDispatcher) {
        lastVm = viewModel()
        lastVm.start()
        advanceTimeBy(3_001L + 2_800L * 4 + 1_000L) // 1 s into the -42 dB pulse
        assertThat(phase).isEqualTo(CalibrationPhase.Playing(4, -42f))

        lastVm.onTap()
        runCurrent()

        assertThat(phase).isEqualTo(CalibrationPhase.Captured(-42f))
        assertThat(haptics.calls).containsExactly("bead")
        assertThat(bells.isPlaying.value).isFalse()
        // The ladder is over: no more pulses.
        advanceTimeBy(30_000L)
        assertThat(bells.played).hasSize(5)
    }

    @Test
    fun tap_inTheFirst700MsOfAPulseIsCreditedToThePreviousOne() = runTest(mainDispatcherRule.testDispatcher) {
        lastVm = viewModel()
        lastVm.start()
        advanceTimeBy(3_001L + 2_800L * 4 + 300L) // 0.3 s into the -42 dB pulse
        lastVm.onTap()
        runCurrent()
        assertThat(phase).isEqualTo(CalibrationPhase.Captured(-45f))
    }

    @Test
    fun tapDuringLeadIn_isIgnored() = runTest(mainDispatcherRule.testDispatcher) {
        lastVm = viewModel()
        lastVm.start()
        advanceTimeBy(1_000L)
        lastVm.onTap()
        runCurrent()
        assertThat(phase).isEqualTo(CalibrationPhase.LeadIn)
        assertThat(haptics.calls).isEmpty()
    }

    @Test
    fun noTap_exhaustsAfterMinus6AndOffersTheLoudestLevel() = runTest(mainDispatcherRule.testDispatcher) {
        lastVm = viewModel()
        lastVm.start()
        advanceUntilIdle()
        assertThat(bells.played).hasSize(17)
        assertThat(bells.played.last().second.attenuationDb).isEqualTo(-6f)
        assertThat(phase).isEqualTo(CalibrationPhase.Exhausted)

        lastVm.useLoudest()
        runCurrent()
        assertThat(phase).isEqualTo(CalibrationPhase.Captured(-6f))
    }

    @Test
    fun previewAndSave_useCueBoostAndStoreTheCurrentStreamStep() = runTest(mainDispatcherRule.testDispatcher) {
        lastVm = viewModel()
        lastVm.start()
        advanceTimeBy(3_001L + 2_800L * 6 + 1_000L) // -36 dB
        lastVm.onTap()
        runCurrent()

        lastVm.previewCaptured()
        assertThat(bells.played.last().second.attenuationDb).isEqualTo(-34f)

        streams[AudioOutput.ALARM] = StreamStep(2, 7)
        lastVm.save()
        runCurrent()

        assertThat(repo.calibrations).containsExactly(Triple(1L, -36f, 2))
        assertThat(repo.get(1L).whisperFloorDb).isEqualTo(-36f)
        assertThat(phase).isEqualTo(CalibrationPhase.Saved)
    }

    @Test
    fun goingToTheBackgroundMidLadder_resetsAndStopsPulses() = runTest(mainDispatcherRule.testDispatcher) {
        lastVm = viewModel()
        lastVm.start()
        advanceTimeBy(3_001L + 2_800L)
        val pulses = bells.played.size

        lastVm.onStop()
        runCurrent()
        assertThat(phase).isEqualTo(CalibrationPhase.Ready)
        assertThat(bells.isPlaying.value).isFalse()
        advanceTimeBy(20_000L)
        assertThat(bells.played).hasSize(pulses)
    }

    // The first resume came before Room emitted, so "Now: step X of Y" stayed hidden.
    @Test
    fun streamStep_isShownForTheProfileOutput_asSoonAsItOpens() = runTest(mainDispatcherRule.testDispatcher) {
        streams[AudioOutput.ALARM] = StreamStep(3, 7)
        lastVm = viewModel()
        assertThat(lastVm.uiState.value.streamStep).isEqualTo(StreamStep(3, 7))
        assertThat(lastVm.uiState.value.profile?.name).isEqualTo("Pillow")
    }

    @Test
    fun aVolumeKeyPress_updatesTheShownStepLive() = runTest(mainDispatcherRule.testDispatcher) {
        lastVm = viewModel()
        streams[AudioOutput.ALARM] = StreamStep(5, 7)
        runCurrent()
        assertThat(lastVm.uiState.value.streamStep).isEqualTo(StreamStep(5, 7))
    }
}
