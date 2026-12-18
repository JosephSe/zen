package dev.zen.feature.liminal.ui.setup

import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.audio.StreamStep
import dev.zen.core.common.AudioOutput
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.FakeStreamVolumes
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.data.PowerState
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.WristCueMode
import dev.zen.feature.liminal.testing.FakeAcousticProfileRepository
import dev.zen.feature.liminal.testing.FakeLiminalController
import dev.zen.feature.liminal.testing.FakeNightHistoryRepository
import dev.zen.feature.liminal.testing.FakePowerStatus
import dev.zen.feature.liminal.testing.FakeWristLink
import dev.zen.feature.liminal.testing.NightFixtures.record
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class NightSetupViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val wall0 = 1_700_000_000_000L
    private val clock = FakeClock(initialElapsedRealtimeMs = 1_000_000L, initialWallTimeMillis = wall0)
    private val controller = FakeLiminalController(clock)
    private val profiles =
        FakeAcousticProfileRepository(
            listOf(AcousticProfile(id = 1L, name = "Pillow"), AcousticProfile(id = 2L, name = "Nightstand", whisperFloorDb = -30f)),
        )
    private val history = FakeNightHistoryRepository()
    private val power = FakePowerStatus()
    private val streams = FakeStreamVolumes()
    private val settings = FakeSettingsRepository()
    private var micGranted = false
    private val wrist = FakeWristLink(reachable = false)

    private fun TestScope.viewModel(): NightSetupViewModel {
        val vm = NightSetupViewModel(profiles, history, controller, power, clock, settings, { micGranted }, wrist, streams)
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun firstNight_defaultsToPassiveTlrOnTheMattressWithTheFirstProfile() = runTest(mainDispatcherRule.testDispatcher) {
        val state = viewModel().uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.choices).isEqualTo(NightChoices(LiminalMode.PASSIVE_TLR, PlacementMode.MATTRESS_PILLOW, profileId = 1L, conditioning = true))
        assertThat(state.canStart).isTrue()
    }

    @Test
    fun laterNights_rememberTheLastNightsChoices() = runTest(mainDispatcherRule.testDispatcher) {
        history.add(record(profileName = "Nightstand", mode = LiminalMode.WBTB_CANWILD, placement = PlacementMode.NIGHTSTAND))
        val state = viewModel().uiState.value
        assertThat(state.choices.mode).isEqualTo(LiminalMode.WBTB_CANWILD)
        assertThat(state.choices.placement).isEqualTo(PlacementMode.NIGHTSTAND)
        assertThat(state.profile?.name).isEqualTo("Nightstand")
    }

    @Test
    fun preview_showsLightsOutAndTheFirstPulseOfEachWindow() = runTest(mainDispatcherRule.testDispatcher) {
        val preview = viewModel().uiState.value.preview
        val lightsOut = wall0 + 3.minutes.inWholeMilliseconds
        assertThat(preview?.lightsOutWall).isEqualTo(lightsOut)
        val gate = lightsOut + (4.hours + 45.minutes).inWholeMilliseconds
        assertThat(preview?.cueWalls).containsExactly(gate, gate + 40.minutes.inWholeMilliseconds, gate + 80.minutes.inWholeMilliseconds).inOrder()
    }

    @Test
    fun wbtbWithoutConditioning_previewsTheWakeBowl() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        vm.onModeSelected(LiminalMode.WBTB_CANWILD)
        vm.onConditioningChanged(false)
        runCurrent()
        assertThat(vm.uiState.value.preview?.cueWalls).containsExactly(wall0 + 5.hours.inWholeMilliseconds)
    }

    // Plugging in or unplugging on this screen changed nothing until the next resume.
    @Test
    fun chargingWarning_onlyForTheMattress_andFollowsTheChargerLive() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        assertThat(vm.uiState.value.chargingOnBedding).isFalse()
        power.state.value = PowerState(isCharging = true, batteryPct = 30)
        runCurrent()
        assertThat(vm.uiState.value.chargingOnBedding).isTrue()
        assertThat(vm.uiState.value.lowBattery).isFalse()
        vm.onPlacementSelected(PlacementMode.NIGHTSTAND)
        runCurrent()
        assertThat(vm.uiState.value.chargingOnBedding).isFalse()

        power.state.value = PowerState(isCharging = false, batteryPct = 30)
        runCurrent()
        assertThat(vm.uiState.value.lowBattery).isTrue()
    }

    // Plan 0002 §3.2: every calibrated dB is relative to the stream step the floor was measured at.
    @Test
    fun aStreamStepChangedSinceCalibration_warnsLive_forTheChosenProfilesStream() = runTest(mainDispatcherRule.testDispatcher) {
        profiles.profiles.value =
            listOf(
                AcousticProfile(id = 1L, name = "Pillow", calibratedStreamStep = 3),
                AcousticProfile(id = 2L, name = "Speaker", calibratedStreamStep = 5, audioOutput = AudioOutput.MEDIA),
            )
        streams[AudioOutput.ALARM] = StreamStep(3, 7)
        streams[AudioOutput.MEDIA] = StreamStep(9, 15)
        val vm = viewModel()
        assertThat(vm.uiState.value.streamStep).isEqualTo(StreamStep(3, 7))
        assertThat(vm.uiState.value.streamChangedSinceCalibration).isFalse()

        streams[AudioOutput.ALARM] = StreamStep(4, 7)
        runCurrent()
        assertThat(vm.uiState.value.streamChangedSinceCalibration).isTrue()

        vm.onProfileSelected(2L)
        runCurrent()
        assertThat(vm.uiState.value.streamStep).isEqualTo(StreamStep(9, 15))
        assertThat(vm.uiState.value.streamChangedSinceCalibration).isTrue()
        assertThat(vm.uiState.value.streamMuted).isFalse()
    }

    @Test
    fun aMutedStream_warnsThatTheChimesWouldBeSilent_insteadOfAStepChange() = runTest(mainDispatcherRule.testDispatcher) {
        streams[AudioOutput.ALARM] = StreamStep(0, 7)
        val vm = viewModel()
        assertThat(vm.uiState.value.streamMuted).isTrue()
        assertThat(vm.uiState.value.streamChangedSinceCalibration).isFalse()

        streams[AudioOutput.ALARM] = StreamStep(1, 7)
        runCurrent()
        assertThat(vm.uiState.value.streamMuted).isFalse()
    }

    @Test
    fun start_buildsTheConfigAndOpensTheNight() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        vm.onProfileSelected(2L)
        vm.onPlacementSelected(PlacementMode.NIGHTSTAND)
        runCurrent()
        var opened = 0
        vm.start { opened++ }
        runCurrent()
        assertThat(opened).isEqualTo(1)
        val config = controller.started.single()
        assertThat(config.profile.name).isEqualTo("Nightstand")
        assertThat(config.placementMode).isEqualTo(PlacementMode.NIGHTSTAND)
        assertThat(config.runBedtimeConditioning).isTrue()
    }

    @Test
    fun start_whileASitRunsShowsBusyAndStays() = runTest(mainDispatcherRule.testDispatcher) {
        controller.busy = true
        val vm = viewModel()
        var opened = 0
        vm.start { opened++ }
        runCurrent()
        assertThat(opened).isEqualTo(0)
        assertThat(vm.uiState.value.busy).isTrue()
        vm.onModeSelected(LiminalMode.WBTB_CANWILD)
        runCurrent()
        assertThat(vm.uiState.value.busy).isFalse()
    }

    @Test
    fun start_whileOurOwnNightRunsReturnsToIt() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        vm.start {}
        runCurrent()
        var opened = 0
        vm.start { opened++ }
        runCurrent()
        assertThat(opened).isEqualTo(1)
        assertThat(controller.started).hasSize(1)
        assertThat(vm.uiState.value.busy).isFalse()
    }

    @Test
    fun legacyWristChoiceDefaultsToCaptureOnly() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        assertThat(vm.uiState.value.choices.wristGate).isFalse()
        assertThat(vm.uiState.value.choices.wristCue).isEqualTo(WristCueMode.OFF)

        vm.onWristGateChanged(true)
        settings.update { it.copy(liminalWristCue = "WRIST_ONLY") }
        runCurrent()

        assertThat(settings.current.liminalWristGate).isTrue()
        assertThat(settings.current.liminalWristCue).isEqualTo("WRIST_ONLY")
        val restored = viewModel()
        restored.start {}
        runCurrent()
        val config = controller.started.single()
        assertThat(config.wristGate).isTrue()
        assertThat(config.contract.captureOnly).isTrue()

        // Remembered for the next night.
        assertThat(viewModel().uiState.value.choices.captureOnly).isTrue()
    }

    @Test
    fun watchStatus_isCheckedOnResume() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        assertThat(vm.uiState.value.watchReachable).isNull()

        vm.refresh()
        runCurrent()
        assertThat(vm.uiState.value.watchReachable).isFalse()

        wrist.reachable = true
        vm.refresh()
        runCurrent()
        assertThat(vm.uiState.value.watchReachable).isTrue()
    }

    @Test
    fun voiceRecall_isOffByDefault_andRemembered() = runTest(mainDispatcherRule.testDispatcher) {
        micGranted = true
        val vm = viewModel()
        assertThat(vm.uiState.value.choices.voiceRecall).isFalse()

        vm.onVoiceRecallChanged(true)
        runCurrent()

        assertThat(settings.current.liminalVoiceRecall).isTrue()
        assertThat(vm.uiState.value.choices.voiceRecall).isTrue()
        assertThat(vm.uiState.value.voiceNeedsMic).isFalse()
        vm.start {}
        runCurrent()
        assertThat(controller.started.single().voiceRecall).isTrue()
    }

    @Test
    fun voiceRecall_withARevokedMicrophone_warns_andTheNightRecordsNothing() = runTest(mainDispatcherRule.testDispatcher) {
        settings.update { ZenSettings(liminalVoiceRecall = true) }
        val vm = viewModel()

        assertThat(vm.uiState.value.choices.voiceRecall).isTrue()
        assertThat(vm.uiState.value.voiceNeedsMic).isTrue()
        vm.start {}
        runCurrent()
        assertThat(controller.started.single().voiceRecall).isFalse()

        micGranted = true
        vm.refresh()
        runCurrent()
        assertThat(vm.uiState.value.voiceNeedsMic).isFalse()
    }

    @Test
    fun aRefusedMicrophone_keepsVoiceRecallOff_andExplainsWhy() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()

        vm.onMicDenied()
        runCurrent()

        assertThat(vm.uiState.value.choices.voiceRecall).isFalse()
        assertThat(settings.current.liminalVoiceRecall).isFalse()
        assertThat(vm.uiState.value.voiceNeedsMic).isTrue()

        vm.onConditioningChanged(false)
        runCurrent()
        assertThat(vm.uiState.value.voiceNeedsMic).isFalse()
    }

    @Test
    fun aSilenceGateTunedOnInsights_movesTheGhostChimesAndReachesTheNight() = runTest(mainDispatcherRule.testDispatcher) {
        settings.update { ZenSettings(liminalSilenceGateMinutes = 300) }
        val vm = viewModel()

        assertThat(vm.uiState.value.choices.silenceGateMinutes).isEqualTo(300)
        val lightsOut = wall0 + 3.minutes.inWholeMilliseconds
        assertThat(vm.uiState.value.preview?.cueWalls?.first()).isEqualTo(lightsOut + 5.hours.inWholeMilliseconds)
        vm.start {}
        runCurrent()
        assertThat(controller.started.single().silenceGate).isEqualTo(5.hours)
    }

    @Test
    fun stopAudition_cancelsOnlySetupPreviewWithoutCallingBellStop() = runTest(mainDispatcherRule.testDispatcher) {
        val bells = FakeBellPlayer()
        val vm =
            NightSetupViewModel(
                profiles = profiles,
                history = history,
                controller = controller,
                powerStatus = power,
                clock = clock,
                settings = settings,
                mic = { micGranted },
                wrist = wrist,
                streamVolumes = streams,
                totemAudition = TotemAudition(bells),
            )
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        vm.onTotemSelected("totem_crystal_drop")
        runCurrent()
        assertThat(bells.played).hasSize(1)

        assertThat(bells.played.single().second.nightDeadlineElapsed).isEqualTo(clock.elapsedRealtime() + 3000L)
        val externalBell = bells.launch(BellCue("bowl_soft"), BellPlaybackSettings(output = AudioOutput.ALARM))
        vm.stopAudition()
        runCurrent()

        assertThat(bells.stopCount).isEqualTo(0)
        assertThat(externalBell.isActive).isTrue()
    }
}
