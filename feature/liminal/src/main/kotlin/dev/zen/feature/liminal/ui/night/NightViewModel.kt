package dev.zen.feature.liminal.ui.night

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.Clock
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.session.ActiveNight
import dev.zen.feature.liminal.session.LiminalController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NightUiState(
    /** `false` until a possible restore after process death has finished. */
    val loaded: Boolean = false,
    /** `null` when there is no night to show (the screen leaves). */
    val model: NightScreenModel? = null,
)

/** Screen-side view of [LiminalController]; the controller owns the night, its haptics and the clock of record. */
@HiltViewModel
class NightViewModel
@Inject
constructor(
    private val controller: LiminalController,
    private val clock: Clock,
    private val haptics: HapticCuePlayer,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private var memoCeiling: Job? = null

    private val loaded = MutableStateFlow(false)

    private val ticker =
        flow {
            while (true) {
                emit(Unit)
                delay(TICK_MS)
            }
        }

    val uiState: StateFlow<NightUiState> =
        combine(controller.night, loaded, controller.recordingMemo, ticker) { night, isLoaded, recording, _ -> state(night, isLoaded, recording) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), state(controller.night.value, isLoaded = false, recording = false))

    init {
        viewModelScope.launch {
            controller.restoreIfNeeded()
            loaded.value = true
        }
    }

    /** Blind tap anywhere: bookmarks, or acknowledges a ringing WBTB wake. Ignored while conditioning. */
    fun tap() {
        if (controller.night.value?.runtime?.phase == NightPhase.CONDITIONING) return
        viewModelScope.launch { controller.tap() }
    }

    /**
     * 2-finger hold: bookmark + record. Runs on the app scope so leaving the screen never strands
     * the microphone; the 3-minute ceiling stops it if the fingers never lift.
     */
    fun startMemo() {
        appScope.launch {
            if (!controller.startVoiceMemo()) return@launch
            memoCeiling?.cancel()
            memoCeiling =
                appScope.launch {
                    delay(MEMO_CEILING_MS)
                    controller.stopVoiceMemo()
                }
        }
    }

    fun stopMemo() {
        memoCeiling?.cancel()
        memoCeiling = null
        appScope.launch { controller.stopVoiceMemo() }
    }

    fun end() {
        viewModelScope.launch { controller.end() }
    }

    fun onHoldStart() = haptics.holdRamp()

    fun onHoldCancel() = haptics.cancel()

    private fun state(night: ActiveNight?, isLoaded: Boolean, recording: Boolean) = NightUiState(
        loaded = isLoaded || night != null,
        model = night?.let { NightScreenModel.from(it.runtime, clock.elapsedRealtime(), recording) },
    )

    companion object {
        private const val TICK_MS = 500L

        /** Plan 0003 §3: a memo never runs longer than 3 minutes. */
        const val MEMO_CEILING_MS = 3 * 60 * 1_000L
    }
}
