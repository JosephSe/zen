package dev.zen.feature.sequences.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.BellPlayer
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.Clock
import dev.zen.core.common.MalaWhisper
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import dev.zen.feature.sequences.domain.InputAuthority
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.authority
import dev.zen.feature.sequences.session.ActiveSession
import dev.zen.feature.sequences.session.SessionController
import dev.zen.feature.sequences.session.SessionKeyRouter
import dev.zen.feature.sequences.ui.mutedBellOutput
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import dev.zen.core.common.BuildConfig as Trials

data class SessionUiState(
    /** `false` until a possible restore after process death has finished. */
    val loaded: Boolean = false,
    /** `null` when there is no session to show (the screen leaves). */
    val model: SessionScreenModel? = null,
    val veilEnabled: Boolean = true,
    val dimAfterSeconds: Int = 10,
    val keepScreenOn: Boolean = true,
    val feelMyPlace: Boolean = false,
    /** The bells' stream is at volume 0: this sit's bells are silent. */
    val mutedOutput: AudioOutput? = null,
)

/** Screen-side view of [SessionController]; the controller owns the session and the clock of record. */
@HiltViewModel
class SessionViewModel
@Inject
constructor(
    private val controller: SessionController,
    settingsRepository: SettingsRepository,
    private val clock: Clock,
    private val haptics: HapticCuePlayer,
    private val keyRouter: SessionKeyRouter,
    bellPlayer: BellPlayer,
) : ViewModel() {
    private val loaded = MutableStateFlow(false)

    private val ticker =
        flow {
            while (true) {
                emit(Unit)
                delay(TICK_MS)
            }
        }

    val uiState: StateFlow<SessionUiState> =
        combine(
            controller.session,
            settingsRepository.settings,
            loaded,
            ticker,
            mutedBellOutput(settingsRepository, bellPlayer).onStart { emit(null) },
        ) { active, settings, isLoaded, _, muted ->
            state(active, settings, isLoaded).copy(mutedOutput = muted)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = state(controller.session.value, ZenSettings(), isLoaded = false),
        )

    /** Stable identity so [SessionKeyRouter.detach] only removes this screen's target. */
    private val volumeDownTarget: () -> Boolean = ::onVolumeDown

    init {
        viewModelScope.launch {
            controller.restoreIfNeeded()
            loaded.value = true
        }
    }

    fun togglePause() {
        val paused = controller.session.value?.runtime?.isPaused ?: return
        viewModelScope.launch { if (paused) controller.resume() else controller.pause() }
    }

    fun stopArrival() {
        viewModelScope.launch { controller.stopArrival() }
    }

    fun skip() {
        viewModelScope.launch { controller.skip() }
    }

    fun end() {
        viewModelScope.launch { controller.end() }
    }

    fun countTap() {
        viewModelScope.launch { controller.recordCountTap() }
    }

    fun onWhisper() {
        val model = uiState.value.model ?: return
        val pulses = MalaWhisper.pulses(model.currentCount, model.targetCount)
        if (pulses > 0) haptics.whisper(pulses)
    }

    fun onHoldStart() = haptics.holdRamp()

    fun onHoldCancel() = haptics.cancel()

    /** Volume Down counts a breath only while a Count stage is running; otherwise it changes volume. */
    fun onVolumeDown(): Boolean {
        if (!countStageRunning(controller.session.value)) return false
        countTap()
        return true
    }

    fun attachVolumeKey() = keyRouter.attach(volumeDownTarget)

    fun detachVolumeKey() = keyRouter.detach(volumeDownTarget)

    override fun onCleared() {
        detachVolumeKey()
    }

    private fun state(active: ActiveSession?, settings: ZenSettings, isLoaded: Boolean) = SessionUiState(
        loaded = isLoaded || active != null,
        model = active?.let { SessionScreenModel.from(it.runtime, clock.elapsedRealtime()) },
        veilEnabled = settings.zeroPhotonVeil,
        dimAfterSeconds = settings.dimAfterSeconds,
        keepScreenOn = settings.keepScreenOn,
        feelMyPlace = Trials.WHISPER && settings.feelMyPlace,
    )

    private fun countStageRunning(active: ActiveSession?): Boolean {
        val runtime = active?.runtime ?: return false
        val cursor = runtime.cursor as? RuntimeCursor.InStage ?: return false
        return runtime.authority() != InputAuthority.WAVE_AUTO && !runtime.isPaused && runtime.plan.stages[cursor.index].spec is StageSpec.Count
    }

    private companion object {
        /** Countdowns round up to whole seconds, so a 250 ms tick is never more than a quarter-second behind. */
        const val TICK_MS = 250L
    }
}
