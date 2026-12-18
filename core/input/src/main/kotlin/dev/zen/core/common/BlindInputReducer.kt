package dev.zen.core.common

import kotlin.math.hypot

/** Practice input surface mode for [BlindInputReducer] (plan 0004 §2.3). */
enum class BlindInputMode {
    COUNT_SIT,
    OTHER_SIT,
    NIGHT_ACTIVE,
    NIGHT_WBTB_WAKE,
    NIGHT_CONDITIONING,
}

/** Normalized pointer, key, focus, and timer events consumed by [BlindInputReducer]. */
sealed interface BlindInputEvent {
    val uptimeMs: Long

    data class PointerDown(
        val pointerId: Int,
        val xDp: Float,
        val yDp: Float,
        override val uptimeMs: Long,
        val interior: Boolean = true,
    ) : BlindInputEvent

    data class PointerMove(
        val pointerId: Int,
        val xDp: Float,
        val yDp: Float,
        override val uptimeMs: Long,
    ) : BlindInputEvent

    data class PointerUp(
        val pointerId: Int,
        val xDp: Float,
        val yDp: Float,
        override val uptimeMs: Long,
    ) : BlindInputEvent

    data class PointerCancel(
        override val uptimeMs: Long,
    ) : BlindInputEvent

    data class FocusLost(
        override val uptimeMs: Long,
    ) : BlindInputEvent

    data class Timeout(
        override val uptimeMs: Long,
    ) : BlindInputEvent

    data class VolumeDown(
        val repeatCount: Int,
        override val uptimeMs: Long,
    ) : BlindInputEvent

    data class ControlsShown(
        override val uptimeMs: Long,
    ) : BlindInputEvent

    data class ControlsHidden(
        override val uptimeMs: Long,
    ) : BlindInputEvent

    data class RevealInteraction(
        override val uptimeMs: Long,
    ) : BlindInputEvent

    data class RevealContactChanged(
        val touching: Boolean,
        val accessibilityFocused: Boolean,
        override val uptimeMs: Long,
    ) : BlindInputEvent
}

/** Single-step action emitted by [BlindInputReducer]. */
enum class BlindInputAction {
    NONE,
    COUNT_TAP,
    NIGHT_BOOKMARK,
    NIGHT_WAKE_ACK,
    REVEAL_CONTROLS,
    HIDE_CONTROLS,
    START_MEMO,
    STOP_MEMO,
    WHISPER,
}

/** Observable state snapshot produced by [BlindInputReducer]. */
data class BlindInputState(
    val revealed: Boolean = false,
    val awaitingReleaseAfterReveal: Boolean = false,
    val recordingMemo: Boolean = false,
    val nextDeadlineMs: Long? = null,
)

/**
 * Pure blind-surface input arbiter (plan 0004 §2.3, §3.2, U3.1).
 *
 * Guarantees exclusive ownership across tap, 900 ms single-finger reveal, 400 ms two-finger memo,
 * third-pointer/cancel/focus-loss cancellation, reveal→release→destructive-hold ordering, and
 * 4 s reveal auto-hide paused by touch or accessibility focus.
 */
class BlindInputReducer(
    mode: BlindInputMode,
    voiceEnabled: Boolean = false,
    revealedInitially: Boolean = false,
    var glyphsEnabled: Boolean = false,
    var whisperEnabled: Boolean = false,
    private val wrist: Boolean = false,
) {
    private data class PointerOrigin(
        val startX: Float,
        val startY: Float,
        val downMs: Long,
    )

    private var currentMode: BlindInputMode = mode
    private var voiceRecallEnabled: Boolean = voiceEnabled
    private var revealed: Boolean = revealedInitially
    private var awaitingReleaseAfterReveal: Boolean = false
    private var recordingMemo: Boolean = false

    private val activePointers = LinkedHashMap<Int, PointerOrigin>()
    private var gestureActive: Boolean = false
    private var gestureCancelled: Boolean = false
    private var maxPointers: Int = 0
    private var gestureDownMs: Long = 0L
    private var gestureTravelExceeded: Boolean = false
    private var stroke: GlyphStroke? = null
    var releasedTag: PhenomenonTag? = null
        private set

    private var twoPointersSinceMs: Long? = null
    private var whispered: Boolean = false
    private var shielded: Boolean = false

    fun setShielded(on: Boolean) {
        shielded = on
        if (on) {
            activePointers.clear()
            gestureCancelled = true
            twoPointersSinceMs = null
        }
    }

    private var revealIdleSinceMs: Long? = null
    private var revealTouching: Boolean = false
    private var revealAccessibilityFocused: Boolean = false

    val state: BlindInputState
        get() =
            BlindInputState(
                revealed = revealed,
                awaitingReleaseAfterReveal = awaitingReleaseAfterReveal,
                recordingMemo = recordingMemo,
                nextDeadlineMs = computeNextDeadlineMs(),
            )

    fun configure(
        mode: BlindInputMode,
        voiceEnabled: Boolean,
        uptimeMs: Long,
    ): BlindInputAction {
        val prevVoice = voiceRecallEnabled
        if (mode != currentMode && gestureActive) gestureCancelled = true
        currentMode = mode
        voiceRecallEnabled = voiceEnabled
        if (recordingMemo && (!voiceEnabled || mode != BlindInputMode.NIGHT_ACTIVE)) {
            recordingMemo = false
            twoPointersSinceMs = null
            gestureCancelled = true
            return BlindInputAction.STOP_MEMO
        }
        if (prevVoice != voiceEnabled || mode != BlindInputMode.NIGHT_ACTIVE) {
            if (!voiceEnabled || mode != BlindInputMode.NIGHT_ACTIVE) {
                twoPointersSinceMs = null
            }
        }
        return onTimeout(uptimeMs)
    }

    fun dispatch(event: BlindInputEvent): BlindInputAction = when (event) {
        is BlindInputEvent.PointerDown -> handlePointerDown(event)
        is BlindInputEvent.PointerMove -> handlePointerMove(event)
        is BlindInputEvent.PointerUp -> handlePointerUp(event)
        is BlindInputEvent.PointerCancel -> handleCancelOrFocusLoss()
        is BlindInputEvent.FocusLost -> handleCancelOrFocusLoss()
        is BlindInputEvent.Timeout -> onTimeout(event.uptimeMs)
        is BlindInputEvent.VolumeDown -> handleVolumeDown(event)
        is BlindInputEvent.ControlsShown -> handleControlsShown(event.uptimeMs)
        is BlindInputEvent.ControlsHidden -> handleControlsHidden()
        is BlindInputEvent.RevealInteraction -> handleRevealInteraction(event.uptimeMs)
        is BlindInputEvent.RevealContactChanged -> handleRevealContactChanged(event)
    }

    private fun handlePointerDown(event: BlindInputEvent.PointerDown): BlindInputAction {
        if (shielded) return BlindInputAction.NONE
        if (event.pointerId in activePointers) {
            return onTimeout(event.uptimeMs)
        }
        if (!gestureActive) {
            gestureActive = true
            gestureCancelled = false
            maxPointers = 0
            gestureDownMs = event.uptimeMs
            releasedTag = null
            stroke = if (glyphsEnabled && event.interior && currentMode in setOf(BlindInputMode.NIGHT_ACTIVE, BlindInputMode.NIGHT_WBTB_WAKE)) GlyphStroke(wrist) else null
            gestureTravelExceeded = false
            twoPointersSinceMs = null
        }
        activePointers[event.pointerId] = PointerOrigin(event.xDp, event.yDp, event.uptimeMs)
        maxPointers = maxOf(maxPointers, activePointers.size)

        if (activePointers.size >= 3) {
            gestureCancelled = true
            twoPointersSinceMs = null
            if (recordingMemo) {
                recordingMemo = false
                return BlindInputAction.STOP_MEMO
            }
            return BlindInputAction.NONE
        }

        if (revealed) {
            revealIdleSinceMs = null
            return BlindInputAction.NONE
        }

        if (activePointers.size == 2 && !gestureCancelled && canStartMemo()) {
            if (twoPointersSinceMs == null) {
                twoPointersSinceMs = event.uptimeMs
            }
        } else if (activePointers.size != 2) {
            twoPointersSinceMs = null
        }

        return onTimeout(event.uptimeMs)
    }

    private fun handlePointerMove(event: BlindInputEvent.PointerMove): BlindInputAction {
        if (shielded) return BlindInputAction.NONE
        val origin = activePointers[event.pointerId] ?: return onTimeout(event.uptimeMs)
        stroke?.move(event.xDp - origin.startX, event.yDp - origin.startY)
        if (hypot(event.xDp - origin.startX, event.yDp - origin.startY) >= TAP_MAX_TRAVEL_DP) {
            gestureTravelExceeded = true
        }
        return onTimeout(event.uptimeMs)
    }

    private fun handlePointerUp(event: BlindInputEvent.PointerUp): BlindInputAction {
        if (shielded) return BlindInputAction.NONE
        val origin = activePointers.remove(event.pointerId)
        if (origin != null && hypot(event.xDp - origin.startX, event.yDp - origin.startY) >= TAP_MAX_TRAVEL_DP) {
            gestureTravelExceeded = true
        }

        if (activePointers.isNotEmpty()) {
            if (activePointers.size < 2 && !recordingMemo) {
                twoPointersSinceMs = null
            }
            return onTimeout(event.uptimeMs)
        }

        val wasRecording = recordingMemo
        val wasAwaitingRelease = awaitingReleaseAfterReveal
        val wasCancelled = gestureCancelled
        val wasTravelExceeded = gestureTravelExceeded
        val gesturePointers = maxPointers
        val downMs = gestureDownMs

        resetGesture()

        if (wasAwaitingRelease) {
            awaitingReleaseAfterReveal = false
            if (revealed && !revealTouching && !revealAccessibilityFocused) {
                revealIdleSinceMs = event.uptimeMs
            }
            return BlindInputAction.NONE
        }

        if (wasRecording) {
            recordingMemo = false
            return BlindInputAction.STOP_MEMO
        }

        if (revealed) {
            if (!revealTouching && !revealAccessibilityFocused) {
                revealIdleSinceMs = event.uptimeMs
            }
            return BlindInputAction.NONE
        }

        if (wasCancelled || gesturePointers != 1 || origin == null) {
            return BlindInputAction.NONE
        }

        val durationMs = event.uptimeMs - downMs
        if (whispered && durationMs < revealHoldMs()) return BlindInputAction.NONE
        if (glyphsEnabled) {
            val tag = stroke?.release(event.xDp - origin.startX, event.yDp - origin.startY, durationMs)
            if (tag != null) {
                if (currentMode == BlindInputMode.NIGHT_ACTIVE) releasedTag = tag
                return tapActionFor(currentMode)
            }
        }
        if (wasTravelExceeded || durationMs < 0L || durationMs > TAP_MAX_DURATION_MS) {
            return BlindInputAction.NONE
        }

        return tapActionFor(currentMode)
    }

    private fun handleCancelOrFocusLoss(): BlindInputAction {
        val wasRecording = recordingMemo
        recordingMemo = false
        awaitingReleaseAfterReveal = false
        activePointers.clear()
        resetGesture()
        if (revealed && !revealTouching && !revealAccessibilityFocused) {
            revealIdleSinceMs = null
        }
        return if (wasRecording) BlindInputAction.STOP_MEMO else BlindInputAction.NONE
    }

    private fun handleVolumeDown(event: BlindInputEvent.VolumeDown): BlindInputAction {
        if (event.repeatCount != 0) return BlindInputAction.NONE
        return if (currentMode == BlindInputMode.COUNT_SIT) BlindInputAction.COUNT_TAP else BlindInputAction.NONE
    }

    private fun handleControlsShown(uptimeMs: Long): BlindInputAction {
        if (revealed) return BlindInputAction.NONE
        revealed = true
        awaitingReleaseAfterReveal = activePointers.isNotEmpty()
        revealIdleSinceMs = if (!awaitingReleaseAfterReveal && !revealTouching && !revealAccessibilityFocused) uptimeMs else null
        return BlindInputAction.REVEAL_CONTROLS
    }

    private fun handleControlsHidden(): BlindInputAction {
        if (!revealed) return BlindInputAction.NONE
        revealed = false
        awaitingReleaseAfterReveal = false
        revealIdleSinceMs = null
        return BlindInputAction.HIDE_CONTROLS
    }

    private fun handleRevealInteraction(uptimeMs: Long): BlindInputAction {
        if (!revealed) return BlindInputAction.NONE
        if (!awaitingReleaseAfterReveal && !revealTouching && !revealAccessibilityFocused && activePointers.isEmpty()) {
            revealIdleSinceMs = uptimeMs
        }
        return BlindInputAction.NONE
    }

    private fun handleRevealContactChanged(event: BlindInputEvent.RevealContactChanged): BlindInputAction {
        revealTouching = event.touching
        revealAccessibilityFocused = event.accessibilityFocused
        if (revealed) {
            if (revealTouching || revealAccessibilityFocused || awaitingReleaseAfterReveal || activePointers.isNotEmpty()) {
                revealIdleSinceMs = null
            } else if (revealIdleSinceMs == null) {
                revealIdleSinceMs = event.uptimeMs
            }
        }
        return BlindInputAction.NONE
    }

    private fun onTimeout(uptimeMs: Long): BlindInputAction {
        if (!revealed && !recordingMemo && !gestureCancelled) {
            if (canStartMemo() && activePointers.size == 2) {
                val since = twoPointersSinceMs
                if (since != null && uptimeMs >= since + MEMO_HOLD_MS) {
                    recordingMemo = true
                    twoPointersSinceMs = null
                    return BlindInputAction.START_MEMO
                }
            }

            if (canWhisper() && !whispered && activePointers.size == 1 && maxPointers == 1 && !gestureTravelExceeded &&
                uptimeMs >= gestureDownMs + WHISPER_HOLD_MS
            ) {
                whispered = true
                return BlindInputAction.WHISPER
            }

            if (canRevealOnHold() && activePointers.size == 1 && maxPointers == 1 && !gestureTravelExceeded) {
                if (uptimeMs >= gestureDownMs + revealHoldMs()) {
                    revealed = true
                    awaitingReleaseAfterReveal = true
                    revealIdleSinceMs = null
                    return BlindInputAction.REVEAL_CONTROLS
                }
            }
        }

        if (revealed && !awaitingReleaseAfterReveal && activePointers.isEmpty() && !revealTouching && !revealAccessibilityFocused) {
            val idleSince = revealIdleSinceMs
            if (idleSince != null && uptimeMs >= idleSince + REVEAL_IDLE_TIMEOUT_MS) {
                revealed = false
                revealIdleSinceMs = null
                return BlindInputAction.HIDE_CONTROLS
            }
        }

        return BlindInputAction.NONE
    }

    private fun computeNextDeadlineMs(): Long? {
        if (revealed) {
            if (awaitingReleaseAfterReveal || activePointers.isNotEmpty() || revealTouching || revealAccessibilityFocused) {
                return null
            }
            return revealIdleSinceMs?.plus(REVEAL_IDLE_TIMEOUT_MS)
        }
        if (recordingMemo || gestureCancelled) return null
        if (canStartMemo() && activePointers.size == 2) {
            return twoPointersSinceMs?.plus(MEMO_HOLD_MS)
        }
        if (canWhisper() && activePointers.size == 1 && maxPointers == 1 && !gestureTravelExceeded) {
            return if (whispered) gestureDownMs + revealHoldMs() else gestureDownMs + WHISPER_HOLD_MS
        }
        if (canRevealOnHold() && activePointers.size == 1 && maxPointers == 1 && !gestureTravelExceeded) {
            return gestureDownMs + revealHoldMs()
        }
        return null
    }

    private fun canStartMemo(): Boolean = voiceRecallEnabled && currentMode == BlindInputMode.NIGHT_ACTIVE

    private fun canRevealOnHold(): Boolean = currentMode != BlindInputMode.NIGHT_CONDITIONING

    private fun canWhisper(): Boolean = whisperEnabled && currentMode == BlindInputMode.COUNT_SIT && !shielded

    private fun revealHoldMs(): Long = if (canWhisper()) WHISPER_REVEAL_MS else REVEAL_HOLD_MS

    private fun resetGesture() {
        activePointers.clear()
        gestureActive = false
        gestureCancelled = false
        maxPointers = 0
        gestureDownMs = 0L
        gestureTravelExceeded = false
        twoPointersSinceMs = null
        whispered = false
    }

    private fun tapActionFor(mode: BlindInputMode): BlindInputAction = when (mode) {
        BlindInputMode.COUNT_SIT -> BlindInputAction.COUNT_TAP
        BlindInputMode.OTHER_SIT -> BlindInputAction.NONE
        BlindInputMode.NIGHT_ACTIVE -> BlindInputAction.NIGHT_BOOKMARK
        BlindInputMode.NIGHT_WBTB_WAKE -> BlindInputAction.NIGHT_WAKE_ACK
        BlindInputMode.NIGHT_CONDITIONING -> BlindInputAction.NONE
    }

    companion object {
        const val TAP_MAX_DURATION_MS = 220L
        const val TAP_MAX_TRAVEL_DP = 12f
        const val REVEAL_HOLD_MS = 900L
        const val WHISPER_HOLD_MS = 520L
        const val WHISPER_REVEAL_MS = 1_100L
        const val MEMO_HOLD_MS = 400L
        const val REVEAL_IDLE_TIMEOUT_MS = 4_000L
    }
}
