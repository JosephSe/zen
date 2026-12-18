package dev.zen.core.designsystem.component

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import dev.zen.core.common.BlindInputAction
import dev.zen.core.common.BlindInputEvent
import dev.zen.core.common.BlindInputMode
import dev.zen.core.common.BlindInputReducer
import dev.zen.core.common.BlindInputState
import dev.zen.core.common.PhenomenonTag
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Compose bridge over [BlindInputReducer] (plan 0004 §2.3, §3.2, U3.1).
 *
 * Keeps raw gesture recognition inside a single pointer detector, synchronizes reveal/memo deadlines,
 * freezes reveal auto-hide on touch or accessibility focus, and enforces release before destructive
 * holds become active.
 */
@Stable
class BlindInputController(
    initialMode: BlindInputMode,
    initialVoiceEnabled: Boolean,
    revealedInitially: Boolean,
    private var onActionCallback: (BlindInputAction) -> Unit,
) {
    private val reducer = BlindInputReducer(initialMode, initialVoiceEnabled, revealedInitially)
    private var lastUptimeMs: Long = 0L
    internal var onGlyph: ((PhenomenonTag) -> Unit)? = null
        set(value) {
            field = value
            reducer.glyphsEnabled = value != null
        }

    var state: BlindInputState by mutableStateOf(reducer.state)
        private set

    internal var revealTouching: Boolean by mutableStateOf(false)
        private set

    internal var revealAccessibilityFocused: Boolean by mutableStateOf(false)
        private set

    internal var revealInteractionTick: Int by mutableIntStateOf(0)
        private set

    fun updateCallback(callback: (BlindInputAction) -> Unit) {
        onActionCallback = callback
    }

    fun setShielded(on: Boolean) {
        reducer.setShielded(on)
    }

    fun setWhisperEnabled(on: Boolean) {
        reducer.whisperEnabled = on
    }

    fun configure(mode: BlindInputMode, voiceEnabled: Boolean) {
        val action = reducer.configure(mode, voiceEnabled, lastUptimeMs)
        syncAndNotify(action)
    }

    fun showControls() {
        val action = reducer.dispatch(BlindInputEvent.ControlsShown(lastUptimeMs))
        syncAndNotify(action)
    }

    fun hideControls() {
        val action = reducer.dispatch(BlindInputEvent.ControlsHidden(lastUptimeMs))
        syncAndNotify(action)
    }

    fun noteRevealInteraction() {
        revealInteractionTick++
        val action = reducer.dispatch(BlindInputEvent.RevealInteraction(lastUptimeMs))
        syncAndNotify(action)
    }

    fun updateRevealTouching(touching: Boolean) {
        if (revealTouching == touching) return
        revealTouching = touching
        val action =
            reducer.dispatch(
                BlindInputEvent.RevealContactChanged(
                    touching = touching,
                    accessibilityFocused = revealAccessibilityFocused,
                    uptimeMs = lastUptimeMs,
                ),
            )
        syncAndNotify(action)
    }

    fun updateRevealAccessibilityFocused(focused: Boolean) {
        if (revealAccessibilityFocused == focused) return
        revealAccessibilityFocused = focused
        val action =
            reducer.dispatch(
                BlindInputEvent.RevealContactChanged(
                    touching = revealTouching,
                    accessibilityFocused = focused,
                    uptimeMs = lastUptimeMs,
                ),
            )
        syncAndNotify(action)
    }

    fun onFocusLost() {
        val action = reducer.dispatch(BlindInputEvent.FocusLost(lastUptimeMs))
        syncAndNotify(action)
    }

    fun currentUptimeMs(): Long = lastUptimeMs

    fun onDeadlineReached(deadlineMs: Long) {
        if (state.nextDeadlineMs != deadlineMs) return
        lastUptimeMs = maxOf(lastUptimeMs, deadlineMs)
        val action = reducer.dispatch(BlindInputEvent.Timeout(deadlineMs))
        syncAndNotify(action)
    }

    internal fun inGestureDeadlineMs(): Long? {
        val snapshot = reducer.state
        return if (snapshot.revealed) null else snapshot.nextDeadlineMs
    }

    internal fun dispatchPointer(event: BlindInputEvent) {
        lastUptimeMs = maxOf(lastUptimeMs, event.uptimeMs)
        val action = reducer.dispatch(event)
        syncAndNotify(action)
    }

    private fun syncAndNotify(action: BlindInputAction) {
        Snapshot.withMutableSnapshot {
            state = reducer.state
        }
        if (action != BlindInputAction.NONE) {
            val tag = reducer.releasedTag
            val capture = onGlyph
            if (action == BlindInputAction.NIGHT_BOOKMARK && tag != null && capture != null) capture(tag) else onActionCallback(action)
        }
    }
}

@Composable
fun rememberBlindInputController(
    mode: BlindInputMode,
    voiceEnabled: Boolean = false,
    revealedInitially: Boolean = false,
    onGlyph: ((PhenomenonTag) -> Unit)? = null,
    onAction: (BlindInputAction) -> Unit,
): BlindInputController {
    val currentOnAction by rememberUpdatedState(onAction)
    val controller =
        remember {
            BlindInputController(
                initialMode = mode,
                initialVoiceEnabled = voiceEnabled,
                revealedInitially = revealedInitially,
                onActionCallback = { currentOnAction(it) },
            )
        }
    controller.updateCallback { currentOnAction(it) }
    controller.onGlyph = onGlyph

    LaunchedEffect(mode, voiceEnabled) {
        controller.configure(mode, voiceEnabled)
    }

    val state = controller.state
    LaunchedEffect(
        state.revealed,
        state.awaitingReleaseAfterReveal,
        controller.revealTouching,
        controller.revealAccessibilityFocused,
        controller.revealInteractionTick,
    ) {
        if (
            state.revealed &&
            !state.awaitingReleaseAfterReveal &&
            !controller.revealTouching &&
            !controller.revealAccessibilityFocused
        ) {
            delay(BlindInputReducer.REVEAL_IDLE_TIMEOUT_MS)
            controller.hideControls()
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.onFocusLost() }
    }

    return controller
}

/** Single-layer pointer recognizer for [BlindInputController]. */
fun Modifier.blindInputSurface(controller: BlindInputController): Modifier = pointerInput(controller) {
    detectBlindInput(controller)
}

/** Tracks touch contact on revealed controls without consuming child pointer events. */
fun Modifier.trackRevealContact(controller: BlindInputController): Modifier = pointerInput(controller) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        controller.updateRevealTouching(true)
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
        } finally {
            controller.updateRevealTouching(false)
        }
    }
}

private suspend fun PointerInputScope.detectBlindInput(controller: BlindInputController) = coroutineScope {
    val pressedPids = LinkedHashSet<Int>()
    var lastNow = 0L
    var timerJob: Job? = null
    var scheduledDeadlineMs: Long? = null

    fun syncDeadlineTimer() {
        val deadline = controller.inGestureDeadlineMs()
        if (deadline == null) {
            timerJob?.cancel()
            timerJob = null
            scheduledDeadlineMs = null
            return
        }
        if (deadline == scheduledDeadlineMs && timerJob?.isActive == true) {
            return
        }
        timerJob?.cancel()
        scheduledDeadlineMs = deadline
        val waitMs = (deadline - lastNow).coerceAtLeast(0L)
        timerJob =
            launch {
                delay(waitMs)
                lastNow = maxOf(lastNow, deadline)
                controller.onDeadlineReached(deadline)
            }
    }

    try {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (controller.state.revealed) {
                return@awaitEachGesture
            }
            val pid0 = down.id.value.toInt()
            pressedPids.clear()
            pressedPids.add(pid0)
            lastNow = down.uptimeMillis
            controller.dispatchPointer(
                BlindInputEvent.PointerDown(
                    pointerId = pid0,
                    xDp = down.position.x / density,
                    yDp = down.position.y / density,
                    uptimeMs = lastNow,
                    interior = down.position.x / density in 24f..(size.width / density - 24f) &&
                        down.position.y / density in 24f..(size.height / density - 24f),
                ),
            )
            syncDeadlineTimer()
            while (pressedPids.isNotEmpty()) {
                val event = awaitPointerEvent()
                lastNow = event.changes.maxOfOrNull { it.uptimeMillis } ?: lastNow
                event.changes.forEach { change ->
                    val pid = change.id.value.toInt()
                    val xDp = change.position.x / density
                    val yDp = change.position.y / density
                    when {
                        change.changedToDownIgnoreConsumed() || (change.pressed && pid !in pressedPids) -> {
                            pressedPids.add(pid)
                            controller.dispatchPointer(BlindInputEvent.PointerDown(pid, xDp, yDp, change.uptimeMillis))
                        }

                        change.changedToUpIgnoreConsumed() || (!change.pressed && pid in pressedPids) -> {
                            pressedPids.remove(pid)
                            controller.dispatchPointer(BlindInputEvent.PointerUp(pid, xDp, yDp, change.uptimeMillis))
                        }

                        change.pressed && pid in pressedPids -> {
                            controller.dispatchPointer(BlindInputEvent.PointerMove(pid, xDp, yDp, change.uptimeMillis))
                        }
                    }
                    change.consume()
                }
                syncDeadlineTimer()
            }
            syncDeadlineTimer()
        }
    } finally {
        timerJob?.cancel()
        if (pressedPids.isNotEmpty()) {
            pressedPids.clear()
            controller.dispatchPointer(BlindInputEvent.PointerCancel(lastNow))
        }
    }
}
