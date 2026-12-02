package dev.zen.feature.liminal.ui.night

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.ThemeMode
import dev.zen.core.designsystem.component.HoldToConfirmButton
import dev.zen.core.designsystem.component.ImmersiveModeEffect
import dev.zen.core.designsystem.component.KeepScreenOnEffect
import dev.zen.core.designsystem.component.ScreenBrightnessEffect
import dev.zen.core.designsystem.component.immersiveSafe
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.ui.conditioning.ConditioningContent
import kotlinx.coroutines.delay

@Composable
fun NightRouteScreen(
    viewModel: NightViewModel,
    onOpenSummary: () -> Unit,
    onExit: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.loaded, state.model == null) {
        if (state.loaded && state.model == null) onExit()
    }
    ImmersiveModeEffect()
    NightScreen(
        model = state.model,
        onTap = viewModel::tap,
        onEnd = viewModel::end,
        onOpenSummary = onOpenSummary,
        onHoldStart = viewModel::onHoldStart,
        onHoldCancel = viewModel::onHoldCancel,
        onMemoStart = viewModel::startMemo,
        onMemoStop = viewModel::stopMemo,
    )
}

/**
 * The overnight screen (plan 0002 §6): always `#000000` + 590 nm amber at 0.01 brightness. During
 * conditioning it guides the 3 minutes; afterwards the whole surface is the Blind 1-Tap Bookmark
 * (or acknowledges a ringing WBTB wake) and End Night needs a 1.5 s hold. A finished night stays
 * dark and lets the screen sleep: the bright summary opens only when asked, never at dawn by itself.
 */
@Composable
fun NightScreen(
    model: NightScreenModel?,
    onTap: () -> Unit,
    onEnd: () -> Unit,
    onOpenSummary: () -> Unit,
    modifier: Modifier = Modifier,
    onHoldStart: () -> Unit = {},
    onHoldCancel: () -> Unit = {},
    onMemoStart: () -> Unit = {},
    onMemoStop: () -> Unit = {},
) {
    ZenTheme(themeMode = ThemeMode.NIGHT_AMBER) {
        KeepScreenOnEffect(model != null && !model.isFinished)
        ScreenBrightnessEffect(dimmed = true)
        // An edge swipe in the dark must not drop to a lit screen: a night is left only through End.
        BackHandler(enabled = model != null && !model.isFinished) {}
        Box(modifier = modifier.fillMaxSize().background(Color.Black).testTag("night_screen")) {
            when {
                model == null -> Unit
                model.phase == NightPhase.CONDITIONING -> ConditioningContent(model, onEnd, onHoldStart, onHoldCancel)
                model.isFinished -> NightComplete(onOpenSummary)
                else -> NightContent(model, onTap, onEnd, onHoldStart, onHoldCancel, onMemoStart, onMemoStop)
            }
        }
    }
}

@Composable
private fun NightContent(
    model: NightScreenModel,
    onTap: () -> Unit,
    onEnd: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldCancel: () -> Unit,
    onMemoStart: () -> Unit,
    onMemoStop: () -> Unit,
) {
    val dim = ZenTheme.colors.veilContent
    val waking = model.phase == NightPhase.WBTB_WAKE
    val tapLabel = stringResource(if (waking) R.string.night_tap_wake else R.string.night_tap_bookmark)
    val memoLabel = stringResource(if (model.recordingMemo) R.string.night_memo_stop else R.string.night_memo_start)
    val memoAction = if (model.recordingMemo) onMemoStop else onMemoStart
    val voiceEnabled = model.voiceRecall && !waking
    val tap by rememberUpdatedState(onTap)
    val memoStart by rememberUpdatedState(onMemoStart)
    val memoStop by rememberUpdatedState(onMemoStop)
    // A memo started from TalkBack has no fingers to lift: leaving the screen or the app ends it.
    if (model.voiceRecall) {
        DisposableEffect(Unit) { onDispose { memoStop() } }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { memoStop() }
    }
    Box(
        modifier =
        Modifier
            .fillMaxSize()
            .pointerInput(voiceEnabled) {
                detectNightTouch(voiceEnabled) { action ->
                    when (action) {
                        NightTouchTracker.Action.TAP -> tap()
                        NightTouchTracker.Action.START_MEMO -> memoStart()
                        NightTouchTracker.Action.STOP_MEMO -> memoStop()
                        NightTouchTracker.Action.NONE -> Unit
                    }
                }
            }.semantics {
                onClick(label = tapLabel) {
                    onTap()
                    true
                }
                if (voiceEnabled || model.recordingMemo) {
                    customActions = listOf(CustomAccessibilityAction(memoLabel) { memoAction().let { true } })
                }
            }.testTag("night_tap_area"),
    )
    Column(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.immersiveSafe).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            DriftingStatus(model)
        }
        HoldToConfirmButton(
            label = stringResource(R.string.night_hold_end),
            onConfirm = onEnd,
            onHoldStart = onHoldStart,
            onHoldCancel = onHoldCancel,
            containerColor = Color.Black,
            contentColor = dim,
            progressColor = dim,
            modifier = Modifier.fillMaxWidth().testTag("night_end"),
        )
    }
}

/** One barely-lit line; it shifts a few pixels each minute so nothing burns into the OLED overnight. */
@Composable
private fun DriftingStatus(model: NightScreenModel) {
    var minute by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DRIFT_PERIOD_MS)
            minute++
        }
    }
    val phase = stringResource(if (model.recordingMemo) R.string.night_memo_recording else phaseLabel(model.phase))
    val text =
        if (model.bookmarks > 0 && !model.recordingMemo) {
            phase + " · " + pluralStringResource(R.plurals.night_bookmarks, model.bookmarks, model.bookmarks)
        } else {
            phase
        }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = ZenTheme.colors.veilContent,
        textAlign = TextAlign.Center,
        modifier =
        Modifier
            .offset { IntOffset((6.dp * ((minute % 5) - 2)).roundToPx(), (8.dp * ((minute % 7) - 3)).roundToPx()) }
            .testTag("night_status")
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun NightComplete(onOpenSummary: () -> Unit) {
    val dim = ZenTheme.colors.veilContent
    Column(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.immersiveSafe).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(R.string.night_phase_finished),
            style = MaterialTheme.typography.titleMedium,
            color = dim,
            modifier = Modifier.testTag("night_complete"),
        )
        OutlinedButton(
            onClick = onOpenSummary,
            colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.Black, contentColor = dim),
            modifier = Modifier.zenMinTouchTarget().testTag("night_open_summary"),
        ) {
            Text(stringResource(R.string.night_open_summary))
        }
    }
}

/**
 * The whole dark surface: one finger taps (bookmark / wake), two fingers held 400 ms record a voice
 * memo until every finger lifts. Leaving the screen mid-memo stops it.
 */
private suspend fun PointerInputScope.detectNightTouch(
    voiceEnabled: Boolean,
    dispatch: (NightTouchTracker.Action) -> Unit,
) {
    val tracker = NightTouchTracker(voiceEnabled)
    try {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var now = down.uptimeMillis
            dispatch(tracker.onPointers(1, now))
            while (true) {
                val deadline = tracker.deadlineMs
                val event =
                    if (deadline == null) {
                        awaitPointerEvent()
                    } else {
                        withTimeoutOrNull((deadline - now).coerceAtLeast(0L)) { awaitPointerEvent() }
                    }
                if (event == null) {
                    now = deadline ?: now
                    dispatch(tracker.onTimeout(now))
                    continue
                }
                now = event.changes.maxOf { it.uptimeMillis }
                val pressed = event.changes.count { it.pressed }
                event.changes.forEach { it.consume() }
                dispatch(tracker.onPointers(pressed, now))
                if (pressed == 0) break
            }
        }
    } finally {
        dispatch(tracker.cancel())
    }
}

internal fun phaseLabel(phase: NightPhase): Int = when (phase) {
    NightPhase.CONDITIONING -> R.string.night_phase_conditioning
    NightPhase.SILENCE_GATE -> R.string.night_screen_sleeping
    NightPhase.WBTB_WAKE -> R.string.night_phase_wake
    NightPhase.WBTB_BRIDGE -> R.string.night_screen_bridge
    NightPhase.REM_WINDOWS -> R.string.night_screen_sleeping
    NightPhase.FINISHED -> R.string.night_phase_finished
}

private const val DRIFT_PERIOD_MS = 60_000L
