package dev.zen.feature.liminal.ui.night

import dev.zen.core.common.BlindInputAction
import dev.zen.core.common.BlindInputEvent
import dev.zen.core.common.BlindInputMode
import dev.zen.core.common.BlindInputReducer

/** Pointer-count adapter for callers without coordinates. Never infers a direction. */
class NightTouchTracker(voiceEnabled: Boolean) {
    enum class Action { NONE, TAP, START_MEMO, STOP_MEMO, REVEAL }

    private val reducer = BlindInputReducer(BlindInputMode.NIGHT_ACTIVE, voiceEnabled)
    private var count = 0
    val deadlineMs: Long? get() = reducer.state.nextDeadlineMs

    fun onPointers(pressed: Int, nowMs: Long): Action {
        require(pressed >= 0)
        var result = Action.NONE
        while (count != pressed) {
            val event = if (pressed > count) {
                BlindInputEvent.PointerDown(count++, 0f, 0f, nowMs)
            } else {
                BlindInputEvent.PointerUp(--count, 0f, 0f, nowMs)
            }
            val action = dispatch(event)
            if (action != Action.NONE) result = action
        }
        return if (result == Action.NONE) onTimeout(nowMs) else result
    }

    fun onTimeout(nowMs: Long) = dispatch(BlindInputEvent.Timeout(nowMs))

    fun cancel(): Action {
        count = 0
        return dispatch(BlindInputEvent.PointerCancel(0))
    }

    private fun dispatch(event: BlindInputEvent) = when (reducer.dispatch(event)) {
        BlindInputAction.NIGHT_BOOKMARK -> Action.TAP
        BlindInputAction.START_MEMO -> Action.START_MEMO
        BlindInputAction.STOP_MEMO -> Action.STOP_MEMO
        BlindInputAction.REVEAL_CONTROLS -> Action.REVEAL
        else -> Action.NONE
    }
}
