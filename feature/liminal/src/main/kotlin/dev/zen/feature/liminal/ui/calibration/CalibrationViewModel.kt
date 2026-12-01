package dev.zen.feature.liminal.ui.calibration

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.audio.StreamStep
import dev.zen.core.audio.StreamVolumes
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.AcousticLevels
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CalibrationLadder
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface CalibrationPhase {
    /** Instructions; nothing plays. */
    data object Ready : CalibrationPhase

    /** [CalibrationLadder.LEAD_IN] of silence so the room settles. */
    data object LeadIn : CalibrationPhase

    data class Playing(val stepIndex: Int, val levelDb: Float) : CalibrationPhase

    /** The listener tapped; [levelDb] is the whisper floor to save. */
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
) {
    val running: Boolean get() = phase is CalibrationPhase.LeadIn || phase is CalibrationPhase.Playing
}

/** Pillow-side whisper-floor calibration (plan 0002 §3.2). */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CalibrationViewModel
@Inject
constructor(
    savedStateHandle: SavedStateHandle,
    private val profiles: AcousticProfileRepository,
    private val audition: TotemAudition,
    private val streamVolumes: StreamVolumes,
    private val haptics: HapticCuePlayer,
) : ViewModel() {
    private val profileId: Long = savedStateHandle.get<Long>(ARG_PROFILE_ID) ?: 0L

    private val profile: StateFlow<Loaded?> =
        profiles
            .observeProfile(profileId)
            .map { Loaded(it) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val phase = MutableStateFlow<CalibrationPhase>(CalibrationPhase.Ready)

    /** The live step of the profile's stream: the volume keys change it during calibration. */
    private val streamStep: Flow<StreamStep> =
        profile
            .map { it?.profile?.audioOutput }
            .distinctUntilChanged()
            .flatMapLatest { output -> output?.let(streamVolumes::observe) ?: flowOf(StreamStep(0, 0)) }

    private var ladderJob: Job? = null
    private var pulseJob: Job? = null
    private var withinReactionGrace = false

    val uiState: StateFlow<CalibrationUiState> =
        combine(profile, phase, streamStep) { loaded, phase, step ->
            CalibrationUiState(loading = loaded == null, profile = loaded?.profile, streamStep = step, phase = phase)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CalibrationUiState())

    fun start() {
        val current = profile.value?.profile ?: return
        stopLadder()
        ladderJob =
            viewModelScope.launch {
                phase.value = CalibrationPhase.LeadIn
                delay(CalibrationLadder.LEAD_IN)
                CalibrationLadder.stepsDb.forEachIndexed { index, levelDb ->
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
        phase.value = CalibrationPhase.Captured(captured)
    }

    /** Accepts −6 dB after an exhausted ladder. */
    fun useLoudest() {
        if (phase.value == CalibrationPhase.Exhausted) phase.value = CalibrationPhase.Captured(CalibrationLadder.stepsDb.last())
    }

    /** Plays one Ghost Chime at the captured floor plus the profile's cue boost. */
    fun previewCaptured() {
        val captured = phase.value as? CalibrationPhase.Captured ?: return
        val current = profile.value?.profile ?: return
        pulseJob?.cancel()
        pulseJob = audition.play(current.totemSoundId, current.audioOutput, AcousticLevels.cueLevelDb(captured.levelDb, current.cueBoostDb))
    }

    fun save() {
        val captured = phase.value as? CalibrationPhase.Captured ?: return
        val current = profile.value?.profile ?: return
        pulseJob?.cancel()
        val step = streamVolumes.step(current.audioOutput).current
        viewModelScope.launch {
            profiles.saveCalibration(current.id, captured.levelDb, step)
            phase.value = CalibrationPhase.Saved
        }
    }

    /** Back to the instructions (also when the screen goes to the background mid-ladder). */
    fun reset() {
        stopLadder()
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
