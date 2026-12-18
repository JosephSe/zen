package dev.zen.feature.liminal.ui.calibration

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.audio.AudioRouteMonitor
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.audio.StreamStep
import dev.zen.core.audio.StreamVolumes
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.datastore.SettingsRepository
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.AcousticLevels
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.AudibilityBracketResult
import dev.zen.feature.liminal.domain.CalibrationFingerprint
import dev.zen.feature.liminal.domain.CalibrationFingerprintCodec
import dev.zen.feature.liminal.domain.CalibrationLadder
import dev.zen.feature.liminal.domain.PlacementMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

sealed interface CalibrationPhase {
    /** Instructions; nothing plays. */
    data object Ready : CalibrationPhase

    /** [CalibrationLadder.LEAD_IN] of silence so the room settles. */
    data object LeadIn : CalibrationPhase

    data class Playing(val stepIndex: Int, val levelDb: Float) : CalibrationPhase

    /** The listener tapped; [levelDb] is the whisper floor to save (always the quieter pass if bracketed). */
    data class Captured(val levelDb: Float) : CalibrationPhase

    /** The ladder reached −6 dB without a tap. */
    data object Exhausted : CalibrationPhase

    /** Saved; the screen closes. */
    data object Saved : CalibrationPhase
}

data class CalibrationUiState(
    val loading: Boolean = true,
    val profile: AcousticProfile? = null,
    val streamStep: StreamStep = StreamStep(0, 0),
    val phase: CalibrationPhase = CalibrationPhase.Ready,
    val audioRoute: AudioRouteInfo = AudioRouteInfo.PHONE_SPEAKER,
    val placement: PlacementMode = PlacementMode.MATTRESS_PILLOW,
    val bracket: AudibilityBracketResult? = null,
    val routeChangedDuringRun: Boolean = false,
) {
    val running: Boolean get() = phase is CalibrationPhase.LeadIn || phase is CalibrationPhase.Playing
}

/**
 * Floor Finder — pillow-side whisper-floor threshold instrument (plan 0002 §3.2, plan 0004 §3.6, U2.3).
 *
 * Preserves the validated [CalibrationLadder] timing unchanged while binding every calibration to
 * the live audio route, stream step, tone, envelope version, and phone placement, plus an optional
 * second-pass audibility bracket that never automatically raises output on divergence.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CalibrationViewModel private constructor(
    savedStateHandle: SavedStateHandle,
    private val profiles: AcousticProfileRepository,
    private val audition: TotemAudition,
    private val streamVolumes: StreamVolumes,
    private val haptics: HapticCuePlayer,
    private val audioRouteMonitor: AudioRouteMonitor?,
    private val settingsRepository: SettingsRepository?,
    @Suppress("UNUSED_PARAMETER") marker: Int,
    private val coordinator: ActivePracticeCoordinator? = null,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        profiles: AcousticProfileRepository,
        audition: TotemAudition,
        streamVolumes: StreamVolumes,
        haptics: HapticCuePlayer,
        audioRouteMonitor: AudioRouteMonitor,
        settingsRepository: SettingsRepository,
        coordinator: ActivePracticeCoordinator? = null,
    ) : this(savedStateHandle, profiles, audition, streamVolumes, haptics, audioRouteMonitor, settingsRepository, 0, coordinator)

    /** 5-argument constructor preserved for existing CalibrationViewModel unit tests. */
    constructor(
        savedStateHandle: SavedStateHandle,
        profiles: AcousticProfileRepository,
        audition: TotemAudition,
        streamVolumes: StreamVolumes,
        haptics: HapticCuePlayer,
    ) : this(savedStateHandle, profiles, audition, streamVolumes, haptics, null, null, 1)

    private val profileId: Long = savedStateHandle.get<Long>(ARG_PROFILE_ID) ?: 0L

    private val profile: StateFlow<Loaded?> =
        profiles
            .observeProfile(profileId)
            .map { Loaded(it) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val phase = MutableStateFlow<CalibrationPhase>(CalibrationPhase.Ready)
    private val placement = MutableStateFlow(PlacementMode.MATTRESS_PILLOW)
    private val bracket = MutableStateFlow<AudibilityBracketResult?>(null)
    private val routeChangedDuringRun = MutableStateFlow(false)

    private val currentRouteFlow: Flow<AudioRouteInfo> =
        audioRouteMonitor?.observeRoute()?.onStart { emit(audioRouteMonitor.currentRoute()) }
            ?: flowOf(AudioRouteInfo.PHONE_SPEAKER)

    private var latestRoute: AudioRouteInfo = audioRouteMonitor?.currentRoute() ?: AudioRouteInfo.PHONE_SPEAKER
    private var runStartRouteId: String? = null
    private var runStep = 0
    private var runProfile: AcousticProfile? = null
    private var runPlacement = PlacementMode.MATTRESS_PILLOW
    private var firstPassDb: Float? = null

    /** The live step of the profile's stream: the volume keys change it during calibration. */
    private val streamStep: Flow<StreamStep> =
        profile
            .map { it?.profile?.audioOutput }
            .distinctUntilChanged()
            .flatMapLatest { output -> output?.let(streamVolumes::observe) ?: flowOf(StreamStep(0, 0)) }

    private var ladderJob: Job? = null
    private var pulseJob: Job? = null
    private var withinReactionGrace = false

    init {
        if (coordinator != null) {
            viewModelScope.launch {
                coordinator.activePractice.collect { active ->
                    if (active != ActivePracticeType.NONE && runProfile?.totemSoundId?.startsWith(ResonanceCatalog.PREFIX) == true) reset()
                }
            }
        }
        if (audioRouteMonitor != null) {
            viewModelScope.launch {
                currentRouteFlow.collect { route ->
                    val previousRouteId = latestRoute.routeId
                    latestRoute = route
                    val running = phase.value is CalibrationPhase.LeadIn || phase.value is CalibrationPhase.Playing
                    if (running && runStartRouteId != null && route.routeId != runStartRouteId && route.routeId != previousRouteId) {
                        // Plan 0004 §3.6 [S12]: route change invalidates an in-progress calibration immediately.
                        stopLadder()
                        firstPassDb = null
                        bracket.value = null
                        routeChangedDuringRun.value = true
                        phase.value = CalibrationPhase.Ready
                    }
                }
            }
        }
    }

    private data class FloorMeta(
        val route: AudioRouteInfo,
        val placement: PlacementMode,
        val bracket: AudibilityBracketResult?,
        val routeChanged: Boolean,
    )

    private val metaFlow: Flow<FloorMeta> =
        combine(currentRouteFlow, placement, bracket, routeChangedDuringRun) { route, place, brk, changed ->
            FloorMeta(route, place, brk, changed)
        }

    val uiState: StateFlow<CalibrationUiState> =
        combine(profile, phase, streamStep, metaFlow) { loaded, phase, step, meta ->
            CalibrationUiState(
                loading = loaded == null,
                profile = loaded?.profile,
                streamStep = step,
                phase = phase,
                audioRoute = meta.route,
                placement = meta.placement,
                bracket = meta.bracket,
                routeChangedDuringRun = meta.routeChanged,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CalibrationUiState())

    fun selectPlacement(mode: PlacementMode) {
        placement.value = mode
    }

    fun start() {
        firstPassDb = null
        bracket.value = null
        routeChangedDuringRun.value = false
        launchLadder()
    }

    /** Optional second pass to bracket perception (plan 0004 §3.6, U2.3). */
    fun startSecondPass() {
        val captured = phase.value as? CalibrationPhase.Captured ?: return
        firstPassDb = captured.levelDb
        bracket.value = null
        routeChangedDuringRun.value = false
        launchLadder()
    }

    private fun launchLadder() {
        val current = profile.value?.profile ?: return
        if (current.totemSoundId.startsWith(ResonanceCatalog.PREFIX)) {
            if (coordinator != null && coordinator.activePractice.value != ActivePracticeType.NONE) return
            if (firstPassDb != null && !sameSetup(current)) {
                reset()
                routeChangedDuringRun.value = true
                return
            }
        }
        runProfile = current
        stopLadder()
        runStartRouteId = audioRouteMonitor?.currentRoute()?.routeId ?: latestRoute.routeId
        runStep = streamVolumes.step(current.audioOutput).current
        runPlacement = placement.value
        ladderJob =
            viewModelScope.launch {
                phase.value = CalibrationPhase.LeadIn
                delay(CalibrationLadder.LEAD_IN)
                CalibrationLadder.stepsDb.forEachIndexed { index, levelDb ->
                    if (current.totemSoundId.startsWith(ResonanceCatalog.PREFIX) && !sameSetup(current)) {
                        reset()
                        routeChangedDuringRun.value = true
                        return@launch
                    }
                    phase.value = CalibrationPhase.Playing(index, levelDb)
                    pulseJob?.cancel()
                    pulseJob = audition.play(current.totemSoundId, current.audioOutput, levelDb)
                    withinReactionGrace = true
                    delay(CalibrationLadder.REACTION_GRACE)
                    withinReactionGrace = false
                    delay(CalibrationLadder.PULSE_INTERVAL - CalibrationLadder.REACTION_GRACE)
                }
                pulseJob?.cancel()
                phase.value = CalibrationPhase.Exhausted
            }
    }

    /** A tap anywhere: the first pulse the listener heard becomes the whisper floor. */
    fun onTap() {
        val playing = phase.value as? CalibrationPhase.Playing ?: return
        val captured = CalibrationLadder.capturedLevelDb(playing.stepIndex, withinReactionGrace)
        stopLadder()
        haptics.beadTick()
        val first = firstPassDb
        if (first != null) {
            val result = AudibilityBracketResult.evaluate(firstPassDb = first, secondPassDb = captured)
            bracket.value = result
            firstPassDb = null
            // Never automatically raise output to compensate for uncertainty: keep the quieter floor.
            phase.value = CalibrationPhase.Captured(result.quieterFloorDb)
        } else {
            phase.value = CalibrationPhase.Captured(captured)
        }
    }

    /** Accepts −6 dB after an exhausted ladder. */
    fun useLoudest() {
        if (phase.value == CalibrationPhase.Exhausted) phase.value = CalibrationPhase.Captured(CalibrationLadder.stepsDb.last())
    }

    /** Plays one Ghost Chime at the captured floor plus the profile's cue boost. */
    fun previewCaptured() {
        val captured = phase.value as? CalibrationPhase.Captured ?: return
        val current = profile.value?.profile ?: return
        if (current.totemSoundId.startsWith(ResonanceCatalog.PREFIX) && !sameSetup(current)) return
        pulseJob?.cancel()
        pulseJob = audition.play(current.totemSoundId, current.audioOutput, AcousticLevels.cueLevelDb(captured.levelDb, current.cueBoostDb))
    }

    private fun sameSetup(current: AcousticProfile): Boolean = current == runProfile && placement.value == runPlacement &&
        runStep > 0 && runStep == streamVolumes.step(current.audioOutput).current &&
        runStartRouteId == (audioRouteMonitor?.currentRoute() ?: latestRoute).routeId

    fun save() {
        val captured = phase.value as? CalibrationPhase.Captured ?: return
        val current = profile.value?.profile ?: return
        pulseJob?.cancel()
        val step = streamVolumes.step(current.audioOutput).current
        val routeNow = audioRouteMonitor?.currentRoute() ?: latestRoute
        val currentBracket = bracket.value
        val currentPlacement = placement.value
        val variant = ResonanceCatalog.bowls.find { it.soundId == current.totemSoundId }
        if (variant != null && !sameSetup(current)) {
            reset()
            routeChangedDuringRun.value = true
            return
        }
        viewModelScope.launch {
            val fingerprint =
                CalibrationFingerprint(
                    routeId = routeNow.routeId,
                    routeLabel = routeNow.label,
                    audioOutputName = current.audioOutput.name,
                    streamStep = step,
                    soundId = current.totemSoundId,
                    resonanceHash = variant?.contentHash,
                    placementModeName = currentPlacement.name,
                    bracketMinDb = currentBracket?.quieterFloorDb,
                    bracketMaxDb = currentBracket?.louderFloorDb,
                )
            profiles.saveCalibration(current.id, captured.levelDb, step, Json.encodeToString(CalibrationFingerprint.serializer(), fingerprint))
            settingsRepository?.update { settings ->
                settings.copy(
                    calibrationFingerprintsJson =
                    CalibrationFingerprintCodec.put(settings.calibrationFingerprintsJson, current.id, fingerprint),
                )
            }
            phase.value = CalibrationPhase.Saved
        }
    }

    /** Stores the scalar band RMS captured when Floor Finder finishes. Raw audio is not kept. */
    fun storeBand(dbfs: Double) {
        val id = profile.value?.profile?.id ?: return
        viewModelScope.launch { profiles.saveBandRms(id, dbfs.toFloat()) }
    }

    /** Back to the instructions (also when the screen goes to the background mid-ladder). */
    fun reset() {
        stopLadder()
        firstPassDb = null
        bracket.value = null
        phase.value = CalibrationPhase.Ready
    }

    fun onStop() {
        if (phase.value is CalibrationPhase.LeadIn || phase.value is CalibrationPhase.Playing) reset()
    }

    override fun onCleared() {
        stopLadder()
    }

    private fun stopLadder() {
        ladderJob?.cancel()
        ladderJob = null
        pulseJob?.cancel()
        pulseJob = null
        withinReactionGrace = false
    }

    private data class Loaded(val profile: AcousticProfile?)

    companion object {
        /** Matches the property name of `CalibrationRoute.profileId`. */
        const val ARG_PROFILE_ID = "profileId"
    }
}
