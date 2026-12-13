package dev.zen.feature.liminal.ui.profile

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.audio.StreamStep
import dev.zen.core.common.AudioOutput
import dev.zen.core.testing.FakeBellPlayer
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
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AcousticProfileViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val repo =
        FakeAcousticProfileRepository(
            listOf(
                AcousticProfile(id = 1L, name = "Pillow", whisperFloorDb = -42f, cueBoostDb = 2f, calibratedStreamStep = 1),
                AcousticProfile(id = 2L, name = "Nightstand"),
            ),
        )
    private val bells = FakeBellPlayer()
    private val streams = FakeStreamVolumes()

    private fun TestScope.viewModel(id: Long = 1L): AcousticProfileViewModel {
        val vm =
            AcousticProfileViewModel(
                savedStateHandle = SavedStateHandle(mapOf(AcousticProfileViewModel.ARG_PROFILE_ID to id)),
                profiles = repo,
                audition = TotemAudition(bells),
                streamVolumes = streams,
                appScope = backgroundScope,
            )
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun loads_profileNameAndDeletability() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        val state = vm.uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.profile?.name).isEqualTo("Pillow")
        assertThat(state.nameInput).isEqualTo("Pillow")
        assertThat(state.canDelete).isTrue()
        assertThat(state.streamChangedSinceCalibration).isFalse()
    }

    @Test
    fun nameEdits_saveAfterAPauseInTyping() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        vm.onNameChange("Pil")
        vm.onNameChange("Pillow (fan on)")
        runCurrent()
        assertThat(vm.uiState.value.nameInput).isEqualTo("Pillow (fan on)")
        assertThat(repo.get(1L).name).isEqualTo("Pillow")

        advanceTimeBy(501L)
        assertThat(repo.get(1L).name).isEqualTo("Pillow (fan on)")
    }

    @Test
    fun totemSelection_savesAndAuditionsAtTheCueLevel() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        vm.onTotemSelected("totem_distant_bowl")
        runCurrent()
        assertThat(repo.get(1L).totemSoundId).isEqualTo("totem_distant_bowl")
        val (cue, settings) = bells.played.single()
        assertThat(cue.soundId).isEqualTo("totem_distant_bowl")
        assertThat(settings.attenuationDb).isEqualTo(-40f)
        assertThat(settings.volumePct).isEqualTo(100f)
    }

    @Test
    fun boostCommit_clampsAndTestPlaysAtFloorPlusBoost() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        vm.onBoostCommitted(5.5f)
        runCurrent()
        assertThat(repo.get(1L).cueBoostDb).isEqualTo(5.5f)

        vm.testNextToPillow()
        assertThat(bells.played.single().second.attenuationDb).isEqualTo(-36.5f)
    }

    @Test
    fun outputAndStreamStep_warnWhenTheStepDiffersFromCalibration() = runTest(mainDispatcherRule.testDispatcher) {
        streams[AudioOutput.MEDIA] = StreamStep(4, 15)
        val vm = viewModel()
        vm.onOutputSelected(AudioOutput.MEDIA)
        runCurrent()
        assertThat(repo.get(1L).audioOutput).isEqualTo(AudioOutput.MEDIA)
        assertThat(vm.uiState.value.streamStep).isEqualTo(StreamStep(4, 15))
        assertThat(vm.uiState.value.streamChangedSinceCalibration).isTrue()
    }

    @Test
    fun delete_isRefusedForTheLastProfile() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        var deleted = 0
        vm.delete { deleted++ }
        runCurrent()
        assertThat(deleted).isEqualTo(1)
        assertThat(repo.profiles.value.map { it.id }).containsExactly(2L)

        val last = viewModel(id = 2L)
        assertThat(last.uiState.value.canDelete).isFalse()
        last.delete { deleted++ }
        runCurrent()
        assertThat(deleted).isEqualTo(1)
        assertThat(repo.profiles.value).hasSize(1)
    }

    @Test
    fun missingProfile_loadsAsNull() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(id = 99L)
        assertThat(vm.uiState.value.loading).isFalse()
        assertThat(vm.uiState.value.profile).isNull()
    }

    // The step was read from the alarm stream before Room had said which stream the profile uses.
    @Test
    fun aMediaProfile_comparesAgainstTheMediaStreamFromTheStart() = runTest(mainDispatcherRule.testDispatcher) {
        repo.profiles.value += AcousticProfile(id = 3L, name = "Speaker", calibratedStreamStep = 4, audioOutput = AudioOutput.MEDIA)
        streams[AudioOutput.MEDIA] = StreamStep(4, 15)
        val vm = viewModel(id = 3L)

        assertThat(vm.uiState.value.streamStep).isEqualTo(StreamStep(4, 15))
        assertThat(vm.uiState.value.streamChangedSinceCalibration).isFalse()
    }

    @Test
    fun aVolumeKeyPress_updatesTheStepAndTheWarningAtOnce() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        assertThat(vm.uiState.value.streamChangedSinceCalibration).isFalse()

        streams[AudioOutput.ALARM] = StreamStep(3, 7)
        runCurrent()

        assertThat(vm.uiState.value.streamStep).isEqualTo(StreamStep(3, 7))
        assertThat(vm.uiState.value.streamChangedSinceCalibration).isTrue()
    }

    @Test
    fun stopPreview_cancelsOnlyProfilePreviewWithoutStoppingOtherBells() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        vm.testNextToPillow()
        runCurrent()
        assertThat(bells.played).hasSize(1)

        val otherBell = bells.launch(BellCue("bowl_soft"), BellPlaybackSettings(output = AudioOutput.ALARM))
        vm.stopPreview()
        runCurrent()

        assertThat(bells.stopCount).isEqualTo(0)
        assertThat(otherBell.isActive).isTrue()
    }
}
