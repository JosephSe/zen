package dev.zen.feature.liminal.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.audio.ResonanceDescriptor
import dev.zen.core.audio.StreamStep
import dev.zen.core.audio.StreamVolumes
import dev.zen.core.common.Clock
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.wrist.WristLink
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.BridgeOptions
import dev.zen.feature.liminal.data.BridgeStore
import dev.zen.feature.liminal.data.MicPermission
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.data.PowerState
import dev.zen.feature.liminal.data.PowerStatus
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightBridgeSelection
import dev.zen.feature.liminal.domain.NightPlans
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.ReturnAnchorPolicy
import dev.zen.feature.liminal.domain.SilenceContract
import dev.zen.feature.liminal.domain.WristCueMode
import dev.zen.feature.liminal.session.LiminalController
import dev.zen.feature.liminal.session.NightStartResult
import dev.zen.feature.liminal.session.ReturnSampler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

data class NightChoices(
    val mode: LiminalMode = LiminalMode.PASSIVE_TLR,
    val placement: PlacementMode = PlacementMode.MATTRESS_PILLOW,
    val profileId: Long? = null,
    val conditioning: Boolean = true,
    /** 2-finger hold voice memos (plan 0003 §3); remembered in settings. */
    val voiceRecall: Boolean = false,
    /** Silence gate tuned on Insights to the wearable's REM cycles; `0` is the protocol default. */
    val silenceGateMinutes: Int = 0,
    /** Pixel Watch REM gate and wrist Ghost Tap (plan 0003 §5); remembered in settings. */
    val wristGate: Boolean = false,
    val wristCue: WristCueMode = WristCueMode.OFF,
    val returnPolicy: ReturnAnchorPolicy = ReturnAnchorPolicy(),
    val glyphs: Boolean = false,
    val captureOnly: Boolean = false,
    val pulses: Int = 1,
    val cutoffMinute: Int = 480,
    val windows: Int = 3,
    val chimeSlot: Int? = null,
)

/** Wall-clock preview of tonight's plan if started now. */
data class NightPlanPreview(
    val lightsOutWall: Long,
    /** First pulse of each Ghost Chime window (`PASSIVE_TLR`), or the wake bowl (`WBTB_CANWILD`). */
    val cueWalls: List<Long>,
    val cutoffWall: Long,
)

data class NightSetupUiState(
    val loading: Boolean = true,
    val profiles: List<AcousticProfile> = emptyList(),
    val choices: NightChoices = NightChoices(),
    val power: PowerState = PowerState(isCharging = false, batteryPct = -1),
    val preview: NightPlanPreview? = null,
    /** A daytime sit is running, so the night could not start. */
    val busy: Boolean = false,
    val starting: Boolean = false,
    val micGranted: Boolean = false,
    /** The microphone request was just refused. */
    val micDenied: Boolean = false,
    /** A paired watch with Zen installed answered; `null` until checked. */
    val watchReachable: Boolean? = null,
    /** Whether the current sovereignty policy allows Data Layer transport at all (plan 0004 U1.1). */
    val watchTransportAvailable: Boolean = true,
    /** The live step of the chosen profile's stream; `null` until read. */
    val streamStep: StreamStep? = null,
    /** A Liminal night is already running (offer returning to it). */
    val nightRunning: Boolean = false,
    val sensorAvailable: Boolean = false,
    val options: BridgeOptions = BridgeOptions(),
    val rejected: Boolean = false,
    val scheduleNote: String? = null,
) {
    val phoneEvidenceAvailable get() = !power.isCharging && sensorAvailable

    /** The chosen profile's stream is off: every chime tonight would be silent. */
    val streamMuted: Boolean get() = streamStep != null && streamStep.max > 0 && streamStep.current == 0

    /** Plan 0002 §3.2: the stream sits at another step than the one the floor was measured at. */
    val streamChangedSinceCalibration: Boolean
        get() {
            val calibrated = profile?.calibratedStreamStep ?: return false
            return streamStep != null && streamStep.max > 0 && !streamMuted && streamStep.current != calibrated
        }

    /** Voice recall is on but the microphone is not allowed (refused or revoked): nights record nothing. */
    val voiceNeedsMic: Boolean get() = (choices.voiceRecall && !micGranted) || micDenied

    val profile: AcousticProfile? get() = profiles.chosen(choices.profileId)

    /** Plan 0002 §1.2: a charging phone does not belong on bedding. */
    val chargingOnBedding: Boolean get() = choices.placement == PlacementMode.MATTRESS_PILLOW && power.isCharging

    val lowBattery: Boolean get() = !power.isCharging && power.batteryPct in 0 until LOW_BATTERY_PCT

    val canStart: Boolean get() = !loading && profile != null && !starting

    val selection: NightBridgeSelection?
        get() {
            val output = profile?.audioOutput ?: return null
            val selected = options.selection(output) ?: return null
            val route = options.route ?: return null
            return selected.takeIf { it.matches(output, choices.placement, route, streamStep?.current ?: 0) }
        }

    companion object {
        const val LOW_BATTERY_PCT = 50
    }
}

/**
 * Liminal setup hub (plan 0002 §8 L3.1): protocol preset, placement with safety guidance, profile and
 * conditioning. Defaults to the choices of the most recent night.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NightSetupViewModel private constructor(
    private val profiles: AcousticProfileRepository,
    private val history: NightHistoryRepository,
    private val controller: LiminalController,
    private val powerStatus: PowerStatus,
    private val clock: Clock,
    private val settings: SettingsRepository,
    private val mic: MicPermission,
    private val wrist: WristLink,
    private val streamVolumes: StreamVolumes,
    private val totemAudition: TotemAudition?,
    @Suppress("UNUSED_PARAMETER") marker: Int,
    private val bridges: BridgeStore? = null,
    private val sampler: ReturnSampler? = null,
    private val haptics: HapticCuePlayer? = null,
) : ViewModel() {
    @Inject
    constructor(
        profiles: AcousticProfileRepository,
        history: NightHistoryRepository,
        controller: LiminalController,
        powerStatus: PowerStatus,
        clock: Clock,
        settings: SettingsRepository,
        mic: MicPermission,
        wrist: WristLink,
        streamVolumes: StreamVolumes,
        totemAudition: TotemAudition,
        bridges: BridgeStore? = null,
        sampler: ReturnSampler? = null,
        haptics: HapticCuePlayer? = null,
    ) : this(profiles, history, controller, powerStatus, clock, settings, mic, wrist, streamVolumes, totemAudition, 0, bridges, sampler, haptics)

    /** 9-argument constructor preserved for existing unit tests. */
    constructor(
        profiles: AcousticProfileRepository,
        history: NightHistoryRepository,
        controller: LiminalController,
        powerStatus: PowerStatus,
        clock: Clock,
        settings: SettingsRepository,
        mic: MicPermission,
        wrist: WristLink,
        streamVolumes: StreamVolumes,
    ) : this(profiles, history, controller, powerStatus, clock, settings, mic, wrist, streamVolumes, null, 1)
    private val choices = MutableStateFlow<NightChoices?>(null)
    private var auditionJob: Job? = null

    /** Live, so plugging in or unplugging on this screen updates the bedding warning at once. */
    private val power: Flow<PowerState> = powerStatus.observe().onStart { emit(powerStatus.current()) }.distinctUntilChanged()
    private val flags = MutableStateFlow(Flags())
    private val micGranted = MutableStateFlow(mic.granted())
    private val watchReachable = MutableStateFlow<Boolean?>(null)

    /** The live step of the chosen profile's stream. */
    private val streamStep: Flow<StreamStep?> =
        combine(profiles.observeProfiles(), choices) { list, chosen -> chosen?.let { list.chosen(it.profileId)?.audioOutput } }
            .distinctUntilChanged()
            .flatMapLatest { output -> output?.let(streamVolumes::observe) ?: flowOf(null) }

    val uiState: StateFlow<NightSetupUiState> =
        combine(
            profiles.observeProfiles(),
            choices,
            power,
            flags,
            combine(micGranted, watchReachable, streamStep, controller.night) { granted, watch, step, active ->
                EnvStatus(granted, watch, step, active?.runtime?.isFinished == false)
            },
        ) { list, chosen, powerState, flag, env ->
            if (chosen == null) {
                NightSetupUiState(
                    power = powerState,
                    micGranted = env.micGranted,
                    watchReachable = env.watchReachable,
                    watchTransportAvailable = wrist.transportAvailable,
                    streamStep = env.streamStep,
                    nightRunning = env.nightRunning,
                )
            } else {
                val state =
                    NightSetupUiState(
                        loading = false,
                        profiles = list,
                        choices = chosen,
                        power = powerState,
                        busy = flag.busy,
                        rejected = flag.rejected,
                        scheduleNote = flag.scheduleNote,
                        starting = flag.starting,
                        micGranted = env.micGranted,
                        micDenied = flag.micDenied,
                        watchReachable = env.watchReachable,
                        watchTransportAvailable = wrist.transportAvailable,
                        streamStep = env.streamStep,
                        nightRunning = env.nightRunning,
                    )
                state.copy(preview = state.profile?.let { preview(config(chosen, it, env.micGranted)) })
            }
        }.combine(bridges?.options ?: flowOf(BridgeOptions())) { state, options ->
            state.copy(options = options, sensorAvailable = sampler?.phoneAvailable() == true)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), NightSetupUiState())

    init {
        viewModelScope.launch {
            val list = profiles.observeProfiles().first()
            val last = history.observeNights().first().firstOrNull()
            val saved = settings.settings.first()
            val savedPlacement = PlacementMode.entries.find { it.name == saved.liminalPlacement }
            val remembered =
                NightChoices(
                    voiceRecall = saved.liminalVoiceRecall,
                    glyphs = saved.silentGlyphs,
                    returnPolicy = runCatching {
                        Json.decodeFromString(ReturnAnchorPolicy.serializer(), saved.returnPolicyJson)
                    }.getOrDefault(ReturnAnchorPolicy()),
                    silenceGateMinutes = saved.liminalSilenceGateMinutes,
                    wristGate = saved.liminalWristGate,
                    wristCue = runCatching { WristCueMode.valueOf(saved.liminalWristCue) }.getOrDefault(WristCueMode.OFF),
                    captureOnly = saved.captureOnly || saved.liminalWristCue != "OFF",
                    pulses = saved.nightPulses.coerceIn(1, 3), cutoffMinute = saved.cutoffMinute.coerceIn(0, 1439),
                    conditioning = saved.nightConditioning,
                    windows = saved.nightWindows.coerceIn(1, 3),
                    chimeSlot = if (saved.nightWindows <= 1) saved.singleChimeSlot.coerceIn(0, 2) else null,
                )
            choices.value =
                if (last == null) {
                    remembered.copy(profileId = list.firstOrNull()?.id, placement = savedPlacement ?: remembered.placement)
                } else {
                    remembered.copy(
                        mode = last.mode,
                        placement = savedPlacement ?: last.placementMode,
                        profileId = (list.firstOrNull { it.name == last.profileName } ?: list.firstOrNull())?.id,
                    )
                }
        }
    }

    fun contract(capture: Boolean, pulses: Int, cutoff: Int) = edit { it.copy(captureOnly = capture, pulses = pulses.coerceIn(1, 3), cutoffMinute = cutoff.coerceIn(0, 1439)) }

    fun onModeSelected(mode: LiminalMode) = edit { it.copy(mode = mode) }

    fun previewGlyph(tag: PhenomenonTag) {
        haptics?.glyph(tag)
    }

    fun enableGlyphs(enabled: Boolean) {
        edit { it.copy(glyphs = enabled) }
        viewModelScope.launch { settings.update { it.copy(silentGlyphs = enabled) } }
    }

    fun onReturnPolicy(policy: ReturnAnchorPolicy) {
        edit { it.copy(returnPolicy = policy) }
        viewModelScope.launch {
            settings.update { it.copy(returnPolicyJson = Json.encodeToString(ReturnAnchorPolicy.serializer(), policy)) }
        }
    }

    fun onPlacementSelected(placement: PlacementMode) {
        edit { it.copy(placement = placement) }
        viewModelScope.launch { settings.update { it.copy(liminalPlacement = placement.name) } }
    }

    fun onProfileSelected(id: Long) = edit { choice ->
        val sound = uiState.value.profiles.firstOrNull { it.id == id }
        choice.copy(profileId = id, placement = sound?.takeIf { it.calibration != null }?.calibratedPlacement ?: choice.placement)
    }

    fun onTotemSelected(totemSoundId: String) {
        val current = uiState.value.profile ?: return
        val canAudition = !uiState.value.nightRunning && !uiState.value.busy
        viewModelScope.launch {
            if (current.totemSoundId != totemSoundId) {
                profiles.update(current.copy(totemSoundId = totemSoundId))
            }
            // Never cut across a running night's or sit's bells.
            if (canAudition) {
                auditionJob?.cancel()
                auditionJob = totemAudition?.play(totemSoundId, current.audioOutput, current.cueLevelDb, clock.elapsedRealtime())
            }
        }
    }

    /** Ends this screen's own totem preview only; a running night's bells are not ours to stop. */
    fun stopAudition() {
        auditionJob?.cancel()
        auditionJob = null
    }

    fun createProfile(name: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val id = profiles.create(name)
            onProfileSelected(id)
            onCreated(id)
        }
    }

    override fun onCleared() {
        stopAudition()
    }

    fun onConditioningChanged(enabled: Boolean) = edit { it.copy(conditioning = enabled) }

    /**
     * Switches 2-finger voice recall and remembers it. The screen asks for the microphone before
     * turning it on, and calls [onMicDenied] instead when refused.
     */
    fun onVoiceRecallChanged(enabled: Boolean) {
        micGranted.value = mic.granted()
        edit { it.copy(voiceRecall = enabled) }
        viewModelScope.launch { settings.update { it.copy(liminalVoiceRecall = enabled) } }
    }

    /** The watch is optional: both choices are remembered and fall back on their own when it is missing. */
    fun onWristGateChanged(enabled: Boolean) {
        edit { it.copy(wristGate = enabled) }
        viewModelScope.launch { settings.update { it.copy(liminalWristGate = enabled) } }
    }

    fun onMicDenied() {
        onVoiceRecallChanged(false)
        flags.value = flags.value.copy(micDenied = true)
    }

    /** Re-reads the microphone permission and the watch (call on resume); the charger and volume are followed live. */
    fun refresh() {
        micGranted.value = mic.granted()
        viewModelScope.launch { watchReachable.value = wrist.reachable() }
    }

    fun selectDraft(id: String?) {
        viewModelScope.launch { settings.update { it.copy(bridgeDraftId = id) } }
    }

    fun calibrate(bowl: ResonanceDescriptor, open: (Long) -> Unit) {
        val output = uiState.value.profile?.audioOutput ?: return
        viewModelScope.launch { bridges?.floorId(bowl, output)?.let(open) }
    }

    fun start(onStarted: () -> Unit) = arm(null, onStarted)

    fun arm(bridge: NightBridgeSelection?, onStarted: () -> Unit) {
        val state = uiState.value
        val profile = state.profile ?: return
        if (flags.value.starting) return
        if (bridge != null && state.selection != bridge) {
            flags.value = Flags(rejected = true)
            return
        }
        stopAudition()
        flags.value = Flags(starting = true)
        viewModelScope.launch {
            val choice = state.choices
            val armed = config(choice, profile, mic.granted(), wrist.transportAvailable).copy(bridge = bridge.takeUnless { choice.captureOnly })
            val blocked = LiminalTimeline.scheduleBlocker(armed, clock.elapsedRealtime(), clock.currentTimeMillis())
            if (blocked != null) {
                flags.value = Flags(scheduleNote = blocked)
                return@launch
            }
            val result = controller.start(armed)
            if (result == NightStartResult.STARTED) {
                settings.update {
                    it.copy(
                        captureOnly = choice.captureOnly,
                        nightPulses = choice.pulses,
                        cutoffMinute = choice.cutoffMinute,
                        nightConditioning = choice.conditioning,
                        liminalWristCue = "OFF",
                        nightWindows = choice.windows,
                        singleChimeSlot = choice.chimeSlot ?: it.singleChimeSlot,
                        liminalPlacement = choice.placement.name,
                    )
                }
            }
            val ownNightRunning = controller.night.value?.runtime?.isFinished == false
            flags.value = Flags(
                busy = result == NightStartResult.BUSY && !ownNightRunning,
                rejected = result == NightStartResult.NEEDS_CALIBRATION,
                scheduleNote = if (result == NightStartResult.NOT_SCHEDULABLE) "That chime does not fit before the cutoff." else null,
            )
            if (result == NightStartResult.STARTED || ownNightRunning) onStarted()
        }
    }

    private fun edit(change: (NightChoices) -> NightChoices) {
        val current = choices.value ?: return
        choices.value = change(current)
        flags.value = flags.value.copy(busy = false, micDenied = false, rejected = false)
    }

    private fun preview(config: LiminalConfig) = projectNight(config, clock.currentTimeMillis())

    private data class Flags(
        val busy: Boolean = false,
        val rejected: Boolean = false,
        val scheduleNote: String? = null,
        val starting: Boolean = false,
        val micDenied: Boolean = false,
    )

    private data class EnvStatus(
        val micGranted: Boolean,
        val watchReachable: Boolean?,
        val streamStep: StreamStep?,
        val nightRunning: Boolean,
    )

    companion object {
        /** Voice recall only reaches the night when the microphone is allowed right now. */
        fun config(
            choices: NightChoices,
            profile: AcousticProfile,
            micGranted: Boolean,
            wristAllowed: Boolean = true,
        ) = NightPlans.build(
            mode = choices.mode,
            profile = profile,
            placement = choices.placement,
            silenceGate = NightPlans.gate(choices.silenceGateMinutes),
            voiceRecall = choices.voiceRecall,
            micGranted = micGranted,
            glyphs = choices.glyphs,
            wristGate = choices.wristGate,
            wristAllowed = wristAllowed,
            wristCue = choices.wristCue,
            pulses = choices.pulses,
            conditioning = choices.conditioning,
            captureOnly = choices.captureOnly,
            cutoffMinute = choices.cutoffMinute,
            windows = choices.windows,
            chimeSlot = choices.chimeSlot,
            returnPolicy = choices.returnPolicy,
        )
    }
}

/** The profile chosen by [id], or the first when it is gone or unset. */
private fun List<AcousticProfile>.chosen(id: Long?): AcousticProfile? = firstOrNull { it.id == id } ?: firstOrNull()
