package dev.zen.feature.liminal.ui.night

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.Clock
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeInputKind
import dev.zen.core.common.PracticeInputSource
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.ReturnAction
import dev.zen.feature.liminal.session.ActiveNight
import dev.zen.feature.liminal.session.LiminalController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class NightUiState(
    /** `false` until a possible restore after process death has finished. */
    val loaded: Boolean = false,
    /** `null` when there is no night to show (the screen leaves). */
    val model: NightScreenModel? = null,
)

/** Screen-side view of [LiminalController]; the controller owns the night, its haptics and the clock of record. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NightViewModel
@Inject
constructor(
    private val controller: LiminalController,
    private val clock: Clock,
    private val haptics: HapticCuePlayer,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    /** `true` to record, `false` to stop; consumed one at a time, so a quick stop never overtakes its start. */
    private val memoRequests = Channel<Boolean>(Channel.UNLIMITED)

    private val loaded = MutableStateFlow(false)

    /** Only the conditioning countdown moves with time; the rest of the night must not wake the CPU. */
    private val ticker =
        controller.night
            .map { it?.runtime?.phase == NightPhase.CONDITIONING }
            .distinctUntilChanged()
            .flatMapLatest { conditioning ->
                flow {
                    emit(Unit)
                    while (conditioning) {
                        delay(TICK_MS)
                        emit(Unit)
                    }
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
        // On the app scope, so leaving the screen never strands the microphone.
        appScope.launch {
            for (record in memoRequests) {
                if (record) controller.startVoiceMemo() else controller.stopVoiceMemo()
            }
        }
    }

    /** Blind tap anywhere: bookmarks, or acknowledges a ringing WBTB wake. The night ignores it while conditioning. */
    fun setQuiet(value: Boolean) {
        appScope.launch { controller.setQuiet(value) }
    }

    fun tap() {
        viewModelScope.launch { controller.tap() }
    }

    fun glyph(tag: PhenomenonTag) {
        appScope.launch { controller.glyph(tag) }
    }

    fun returnAction(action: ReturnAction) {
        viewModelScope.launch { controller.returnAction(action) }
    }

    /** 2-finger hold (or its TalkBack action): bookmark + record. */
    fun startMemo() {
        memoRequests.trySend(true)
    }

    fun stopMemo() {
        memoRequests.trySend(false)
    }

    override fun onCleared() {
        memoRequests.trySend(false)
        memoRequests.close()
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

    private companion object {
        const val TICK_MS = 500L
    }
}
