package dev.zen.feature.liminal.ui.calibration

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.audio.StreamStep
import dev.zen.core.common.AudioOutput
import dev.zen.core.testing.FakeAudioRouteMonitor
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.FakeStreamVolumes
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CalibrationFingerprintCodec
import dev.zen.feature.liminal.domain.PlacementMode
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
class FloorFinderTest {
    @Test
    fun strikeFreeFloorBindsTheAuditionAndRejectsStepChangeAfterCapture() = runTest(mainDispatcherRule.testDispatcher) {
        val bowl = ResonanceCatalog.bowls[2]
        repo.update(repo.get(1L).copy(totemSoundId = bowl.soundId))
        val vm = createVm()
        vm.start()
        advanceTimeBy(4000)
        assertThat(bells.played.single().first.soundId).isEqualTo(bowl.soundId)
        vm.onTap()
        streams[AudioOutput.ALARM] = StreamStep(2, 7)
        vm.save()
        runCurrent()
        assertThat(repo.calibrations).isEmpty()
        vm.start()
        advanceTimeBy(4000)
        vm.onTap()
        vm.save()
        runCurrent()
        val saved = CalibrationFingerprintCodec.decode(settingsRepo.current.calibrationFingerprintsJson).getValue(1L)
        assertThat(saved.resonanceHash).isEqualTo(bowl.contentHash)
        assertThat(saved.streamStep).isEqualTo(2)
    }

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val repo =
        FakeAcousticProfileRepository(
            listOf(AcousticProfile(id = 1L, name = "Pillow", totemSoundId = "totem_theta_shimmer", cueBoostDb = 2f, calibratedStreamStep = 1)),
        )
    private val bells = FakeBellPlayer()
    private val haptics = FakeHapticCuePlayer()
    private val streams = FakeStreamVolumes()
    private val routes = FakeAudioRouteMonitor(AudioRouteInfo.PHONE_SPEAKER)
    private val settingsRepo = FakeSettingsRepository()

    private fun TestScope.createVm(): CalibrationViewModel {
        val vm =
            CalibrationViewModel(
                savedStateHandle = SavedStateHandle(mapOf(CalibrationViewModel.ARG_PROFILE_ID to 1L)),
                profiles = repo,
                audition = TotemAudition(bells),
                streamVolumes = streams,
                haptics = haptics,
                audioRouteMonitor = routes,
                settingsRepository = settingsRepo,
            )
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun routeChangeMidLadder_stopsLadderAndFlagsWarning() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = createVm()
        vm.start()
        advanceTimeBy(3_001L + 1_000L)
        assertThat(vm.uiState.value.phase).isInstanceOf(CalibrationPhase.Playing::class.java)

        routes.setRoute(AudioRouteInfo(routeId = "bt:earbuds", label = "Bluetooth (Earbuds)", isExternal = true))
        runCurrent()

        assertThat(vm.uiState.value.phase).isEqualTo(CalibrationPhase.Ready)
        assertThat(vm.uiState.value.routeChangedDuringRun).isTrue()
        assertThat(bells.isPlaying.value).isFalse()
    }

    @Test
    fun secondPassDivergingOver6Db_warnsAndKeepsQuieterFloorWithoutRaisingOutput() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = createVm()
        vm.selectPlacement(PlacementMode.NIGHTSTAND)

        // Pass 1: tap at -45 dBFS (step 3)
        vm.start()
        advanceTimeBy(3_001L + 2_800L * 3 + 1_000L)
        vm.onTap()
        runCurrent()
        assertThat(vm.uiState.value.phase).isEqualTo(CalibrationPhase.Captured(-45f))

        // Pass 2: tap at -36 dBFS (step 6, +9 dB divergence > 6 dB)
        vm.startSecondPass()
        advanceTimeBy(3_001L + 2_800L * 6 + 1_000L)
        vm.onTap()
        runCurrent()

        val state = vm.uiState.value
        assertThat(state.bracket?.diverged).isTrue()
        assertThat(state.bracket?.quieterFloorDb).isEqualTo(-45f)
        assertThat(state.bracket?.louderFloorDb).isEqualTo(-36f)
        // Always retains quieter floor (-45 dBFS), never raises output!
        assertThat(state.phase).isEqualTo(CalibrationPhase.Captured(-45f))

        streams[AudioOutput.ALARM] = StreamStep(2, 7)
        vm.save()
        runCurrent()

        val fingerprints = CalibrationFingerprintCodec.decode(settingsRepo.current.calibrationFingerprintsJson)
        val saved = fingerprints[1L]
        assertThat(saved).isNotNull()
        assertThat(saved?.routeId).isEqualTo("speaker")
        assertThat(saved?.streamStep).isEqualTo(2)
        assertThat(saved?.placementModeName).isEqualTo(PlacementMode.NIGHTSTAND.name)
        assertThat(saved?.bracketMinDb).isEqualTo(-45f)
        assertThat(saved?.bracketMaxDb).isEqualTo(-36f)
    }
}
