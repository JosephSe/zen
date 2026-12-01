package dev.zen.feature.liminal.ui.night

/**
 * Pure recognizer for the dark night surface (plan 0003 §3). A one-finger touch is the blind
 * bookmark tap, whatever its length. Two or more fingers held for [holdMs] start a voice memo, and
 * the memo stops when every finger has lifted, so lifting one finger by accident keeps recording.
 * Two fingers lifted before [holdMs] do nothing, so a failed hold never bookmarks twice.
 */
class NightTouchTracker(
    private val voiceEnabled: Boolean,
    private val holdMs: Long = HOLD_MS,
) {
    enum class Action { NONE, TAP, START_MEMO, STOP_MEMO }

    private var active = false
    private var maxPointers = 0
    private var twoSince: Long? = null
    private var recording = false

    /** When [onTimeout] should run if no pointer changes first; `null` when nothing is pending. */
    val deadlineMs: Long?
        get() = twoSince?.takeIf { !recording }?.plus(holdMs)

    /** The number of pressed pointers is now [pressed]. */
    fun onPointers(pressed: Int, nowMs: Long): Action {
        if (pressed == 0) return finish()
        if (!active) {
            active = true
            maxPointers = 0
        }
        maxPointers = maxOf(maxPointers, pressed)
        if (!recording) {
            twoSince =
                when {
                    !voiceEnabled || pressed < 2 -> null
                    else -> twoSince ?: nowMs
                }
        }
        return onTimeout(nowMs)
    }

    fun onTimeout(nowMs: Long): Action {
        val deadline = deadlineMs ?: return Action.NONE
        if (nowMs < deadline) return Action.NONE
        recording = true
        return Action.START_MEMO
    }

    /** The gesture was taken away (screen left, pointer input reset). */
    fun cancel(): Action {
        val action = if (recording) Action.STOP_MEMO else Action.NONE
        reset()
        return action
    }

    private fun finish(): Action {
        val action =
            when {
                !active -> Action.NONE
                recording -> Action.STOP_MEMO
                maxPointers == 1 -> Action.TAP
                else -> Action.NONE
            }
        reset()
        return action
    }

    private fun reset() {
        active = false
        maxPointers = 0
        twoSince = null
        recording = false
    }

    companion object {
        const val HOLD_MS = 400L
    }
}
