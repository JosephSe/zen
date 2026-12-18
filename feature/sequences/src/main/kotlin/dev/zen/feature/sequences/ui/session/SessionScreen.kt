package dev.zen.feature.sequences.ui.session

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.BlindInputAction
import dev.zen.core.common.BlindInputMode
import dev.zen.core.common.BlindInputReducer
import dev.zen.core.common.DurationFormatter
import dev.zen.core.designsystem.component.ActivePracticeTheme
import dev.zen.core.designsystem.component.ApertureSpec
import dev.zen.core.designsystem.component.FaceDownEffect
import dev.zen.core.designsystem.component.HoldToConfirmButton
import dev.zen.core.designsystem.component.ImmersiveModeEffect
import dev.zen.core.designsystem.component.KeepScreenOnEffect
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.ScreenBrightnessEffect
import dev.zen.core.designsystem.component.SessionAperture
import dev.zen.core.designsystem.component.ZeroPhotonVeil
import dev.zen.core.designsystem.component.blindInputSurface
import dev.zen.core.designsystem.component.hiddenUnderVeil
import dev.zen.core.designsystem.component.immersiveSafe
import dev.zen.core.designsystem.component.practiceDigits
import dev.zen.core.designsystem.component.rememberBlindInputController
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.session.SessionPhase
import dev.zen.feature.sequences.ui.FittedReadout
import dev.zen.feature.sequences.ui.bellStreamName
import kotlinx.coroutines.delay

@Composable
fun SessionRouteScreen(
    viewModel: SessionViewModel,
    onFinished: () -> Unit,
    onExit: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val model = state.model

    LaunchedEffect(state.loaded, model == null, model?.isFinished) {
        when {
            model?.isFinished == true -> onFinished()
            state.loaded && model == null -> onExit()
        }
    }
    DisposableEffect(viewModel) {
        viewModel.attachVolumeKey()
        onDispose { viewModel.detachVolumeKey() }
    }
    ImmersiveModeEffect()
    KeepScreenOnEffect(state.keepScreenOn)

    if (model != null && !model.isFinished) {
        SessionScreen(
            model = model,
            veilEnabled = state.veilEnabled,
            dimAfterSeconds = state.dimAfterSeconds,
            onTogglePause = viewModel::togglePause,
            onSkip = if (model.arriving) viewModel::stopArrival else viewModel::skip,
            onEnd = viewModel::end,
            onCountTap = viewModel::countTap,
            onWhisper = viewModel::onWhisper,
            feelMyPlace = state.feelMyPlace,
            onHoldStart = viewModel::onHoldStart,
            onHoldCancel = viewModel::onHoldCancel,
            mutedOutput = state.mutedOutput,
        )
    } else {
        Box(Modifier.fillMaxSize().background(Color.Black))
    }
}

/**
 * Eyes-closed session canvas (plan §4.5, updated for plan 0004 §2.3, §3.2, U3.1).
 *
 * After [veilDelayMs] without touch or focus, the Zero-Photon black veil falls. Under the veil,
 * [BlindInputReducer] enforces exclusive tap vs. 900 ms reveal: Count sits count a breath on tap
 * (`<= 220 ms`, `< 12 dp`) without lifting the veil; other stages ignore raw taps; holding 900 ms
 * reveals controls, keeping Skip/End disabled until the reveal finger releases, then hides again
 * after 4 s of inactivity (paused by touch or accessibility focus).
 */
@Composable
fun SessionScreen(
    model: SessionScreenModel,
    veilEnabled: Boolean,
    dimAfterSeconds: Int,
    onTogglePause: () -> Unit,
    onSkip: () -> Unit,
    onEnd: () -> Unit,
    onCountTap: () -> Unit,
    modifier: Modifier = Modifier,
    onHoldStart: () -> Unit = {},
    onHoldCancel: () -> Unit = {},
    mutedOutput: AudioOutput? = null,
    onWhisper: () -> Unit = {},
    feelMyPlace: Boolean = false,
) {
    ActivePracticeTheme {
        ActiveSit(
            model, veilEnabled, dimAfterSeconds, onTogglePause, onSkip, onEnd, onCountTap,
            modifier, onHoldStart, onHoldCancel, mutedOutput, onWhisper, feelMyPlace,
        )
    }
}

@Composable
private fun ActiveSit(
    model: SessionScreenModel,
    veilEnabled: Boolean,
    dimAfterSeconds: Int,
    onTogglePause: () -> Unit,
    onSkip: () -> Unit,
    onEnd: () -> Unit,
    onCountTap: () -> Unit,
    modifier: Modifier,
    onHoldStart: () -> Unit,
    onHoldCancel: () -> Unit,
    mutedOutput: AudioOutput?,
    onWhisper: () -> Unit,
    feelMyPlace: Boolean,
) {
    var veiled by remember { mutableStateOf(false) }
    var revealedFromVeil by remember { mutableStateOf(false) }
    var wakeCount by remember { mutableIntStateOf(0) }
    var touching by remember { mutableStateOf(false) }
    var controlsFocused by remember { mutableStateOf(false) }
    val veilAllowed = veilEnabled && !model.isPaused && !model.arriving
    val delayMs = veilDelayMs(model.phase, dimAfterSeconds)

    val currentOnCountTap by rememberUpdatedState(onCountTap)
    val currentOnWhisper by rememberUpdatedState(onWhisper)
    lateinit var veilBlindController: dev.zen.core.designsystem.component.BlindInputController
    val revealFromVeil: () -> Unit = {
        revealedFromVeil = true
        veiled = false
        wakeCount += 1
    }
    val currentRevealFromVeil by rememberUpdatedState(revealFromVeil)
    val veilMode = if (model.acceptsCountTaps) BlindInputMode.COUNT_SIT else BlindInputMode.OTHER_SIT
    veilBlindController =
        rememberBlindInputController(mode = veilMode) { action ->
            when (action) {
                BlindInputAction.COUNT_TAP -> currentOnCountTap()
                BlindInputAction.WHISPER -> currentOnWhisper()
                BlindInputAction.REVEAL_CONTROLS -> currentRevealFromVeil()
                else -> Unit
            }
        }
    LaunchedEffect(feelMyPlace) { veilBlindController.setWhisperEnabled(feelMyPlace && model.acceptsCountTaps) }
    FaceDownEffect(active = true) { veilBlindController.setShielded(it) }
    val awaitingReleaseAfterReveal = veilBlindController.state.awaitingReleaseAfterReveal

    LaunchedEffect(veiled) {
        if (veiled) {
            veilBlindController.hideControls()
        }
    }

    LaunchedEffect(wakeCount, veilAllowed, delayMs, revealedFromVeil, touching, controlsFocused, awaitingReleaseAfterReveal) {
        if (!veilAllowed) {
            veiled = false
            revealedFromVeil = false
            return@LaunchedEffect
        }
        // A stage change under the veil keeps it down; a finger or semantic focus freezes the timer.
        if (veiled || touching || controlsFocused || awaitingReleaseAfterReveal) return@LaunchedEffect
        delay(if (revealedFromVeil) BlindInputReducer.REVEAL_IDLE_TIMEOUT_MS else delayMs)
        veiled = true
        revealedFromVeil = false
    }

    val wake: () -> Unit = {
        veiled = false
        revealedFromVeil = false
        wakeCount += 1
    }
    val returnToDarkness: () -> Unit = {
        if (veilAllowed) {
            veiled = true
            revealedFromVeil = false
        }
    }

    // Freeze hidden under-veil UI state so a 250 ms timer tick does not recompose invisible chrome.
    var displayModel by remember { mutableStateOf(model) }
    if (!veiled) {
        displayModel = model
    }

    ScreenBrightnessEffect(dimmed = veiled)
    // An edge swipe in the dark must not drop to a lit screen: a sit is left only through End.
    BackHandler {}

    val readout = readoutFor(displayModel)
    val countLabel = stringResource(R.string.session_cd_count_breath)
    val wakeLabel = stringResource(R.string.session_cd_show_controls)
    val countHint = stringResource(R.string.session_count_hint)

    Box(
        modifier =
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("session_root")
            .onTouchChange { touching = it },
    ) {
        Box(
            modifier =
            Modifier
                .fillMaxSize()
                .hiddenUnderVeil(veiled)
                .testTag("session_canvas")
                .semantics { contentDescription = if (displayModel.acceptsCountTaps) countHint else wakeLabel }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = if (displayModel.acceptsCountTaps) countLabel else wakeLabel,
                    onLongClick = wake,
                    onClick = {
                        if (displayModel.acceptsCountTaps) onCountTap()
                        wake()
                    },
                ),
        )

        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .hiddenUnderVeil(veiled)
                .onFocusChanged { controlsFocused = it.hasFocus }
                .windowInsetsPadding(WindowInsets.immersiveSafe)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            SessionHeader(displayModel, mutedOutput)
            displayModel.groundStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            val apertureSpec =
                when {
                    displayModel.isRepeatStage ->
                        ApertureSpec.Repeat(
                            stepProgress = displayModel.stageProgress,
                            isBreak = displayModel.repeatStepName == "Break",
                        )

                    displayModel.phase == SessionPhase.COUNT ->
                        ApertureSpec.Count(
                            current = displayModel.currentCount,
                            target = displayModel.targetCount,
                            waveElevation = displayModel.waveElevation,
                        )

                    displayModel.phase == SessionPhase.OPEN_BEFORE_HORIZON || displayModel.phase == SessionPhase.OPEN_PAST_HORIZON ->
                        ApertureSpec.OpenHorizon(
                            minimumProgress = displayModel.stageProgress,
                            horizonReached = displayModel.phase == SessionPhase.OPEN_PAST_HORIZON,
                        )

                    else ->
                        ApertureSpec.Timed(
                            progress = displayModel.stageProgress,
                            waveElevation = displayModel.waveElevation,
                        )
                }

            SessionAperture(
                spec = apertureSpec,
                trackColor = MaterialTheme.colorScheme.onBackground.copy(alpha = .25f),
                dimmed = displayModel.isPaused,
                // Shrinks (never grows) when 200% text leaves less height, so the controls stay on screen.
                modifier =
                Modifier
                    .weight(1f, fill = false)
                    .padding(vertical = 8.dp)
                    .widthIn(max = RING_MAX_SIZE)
                    .aspectRatio(1f, matchHeightConstraintsFirst = true)
                    .testTag("session_ring"),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(READOUT_WIDTH_FRACTION),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (displayModel.isRepeatStage) {
                        Text(
                            text = displayModel.repeatStepName.orEmpty(),
                            style = PracticeHeading,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("session_repeat_step"),
                        )
                        Text(
                            text = displayModel.repeatRoundLabel.orEmpty(),
                            style = ZenTheme.typographyTokens.secondaryReadable,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("session_repeat_round"),
                        )
                    }
                    FittedReadout(
                        text = readout.main,
                        style = (if (displayModel.phase == SessionPhase.COUNT) ZenTheme.typographyTokens.countReadout else ZenTheme.typographyTokens.timerHero).practiceDigits(),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.fillMaxWidth().testTag("session_readout"),
                    )
                    readout.caption?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("session_caption"),
                        )
                    }
                }
            }
            if (displayModel.phase == SessionPhase.COUNT) {
                Text(
                    text = stringResource(R.string.session_count_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            SessionControls(
                isPaused = displayModel.isPaused,
                arriving = displayModel.arriving,
                holdsEnabled = !awaitingReleaseAfterReveal,
                showReturnToDarkness = revealedFromVeil && veilAllowed,
                onTogglePause = {
                    wakeCount += 1
                    onTogglePause()
                },
                onSkip = onSkip,
                onEnd = onEnd,
                onReturnToDarkness = returnToDarkness,
                onHoldStart = onHoldStart,
                onHoldCancel = onHoldCancel,
            )
        }

        ZeroPhotonVeil(
            visible = veiled,
            pitchBlack = true,
            surfaceSemantics =
            Modifier.semantics {
                if (model.acceptsCountTaps) {
                    onClick(label = countLabel) {
                        currentOnCountTap()
                        true
                    }
                    customActions =
                        listOf(
                            CustomAccessibilityAction(wakeLabel) {
                                currentRevealFromVeil()
                                true
                            },
                        )
                } else {
                    onClick(label = wakeLabel) {
                        currentRevealFromVeil()
                        true
                    }
                }
            },
        )
        // Keeps the active reveal-hold gesture alive across the veil's exit animation until PointerUp.
        if (veiled || awaitingReleaseAfterReveal) {
            Box(Modifier.fillMaxSize().blindInputSurface(veilBlindController))
        }
    }
}

/** Reports whether any finger is on this layout or its children, without consuming anything. */
private fun Modifier.onTouchChange(onChange: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            onChange(event.changes.any { it.pressed })
        }
    }
}

@Composable
private fun SessionHeader(model: SessionScreenModel, mutedOutput: AudioOutput?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Dim, like the rest of the header: a dark-room screen, and the veil hides it with the rest.
        if (mutedOutput != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.testTag("session_muted_output").semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Text(
                    text = stringResource(R.string.session_output_muted, stringResource(mutedOutput.bellStreamName()).replaceFirstChar { it.uppercase() }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Text(
            text = model.sequenceName.ifBlank { stringResource(R.string.session_untitled) },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (model.stageIndex >= 0) {
            val name = model.stageName.ifBlank { stringResource(R.string.session_stage_fallback, model.stageIndex + 1) }
            Text(
                text = stringResource(R.string.session_stage_of, name, model.stageIndex + 1, model.stageCount),
                style = PracticeHeading,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                // Polite live region: TalkBack announces each stage transition without interrupting.
                modifier =
                Modifier
                    .testTag("session_stage_label")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun SessionControls(
    arriving: Boolean,
    isPaused: Boolean,
    holdsEnabled: Boolean,
    showReturnToDarkness: Boolean,
    onTogglePause: () -> Unit,
    onSkip: () -> Unit,
    onEnd: () -> Unit,
    onReturnToDarkness: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldCancel: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PracticeButton(
                label = stringResource(if (isPaused) R.string.session_action_resume else R.string.session_action_pause),
                onClick = onTogglePause,
                modifier = Modifier.weight(1f).testTag("session_pause"),
            )
            if (showReturnToDarkness) {
                OutlinedButton(
                    onClick = onReturnToDarkness,
                    modifier = Modifier.weight(1f).zenMinTouchTarget().testTag("session_return_darkness"),
                ) {
                    Text(stringResource(R.string.session_return_darkness))
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (arriving) {
                OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f).testTag("arrival_stop")) { Text("Stop pacing") }
            } else {
                HoldToConfirmButton(
                    shape = RoundedCornerShape(50),
                    label = stringResource(R.string.session_hold_skip),
                    onConfirm = onSkip,
                    enabled = holdsEnabled,
                    onHoldStart = onHoldStart,
                    onHoldCancel = onHoldCancel,
                    modifier = Modifier.weight(1f).testTag("session_skip"),
                )
            }
            HoldToConfirmButton(
                shape = RoundedCornerShape(50),
                label = stringResource(R.string.session_hold_end),
                onConfirm = onEnd,
                enabled = holdsEnabled,
                onHoldStart = onHoldStart,
                onHoldCancel = onHoldCancel,
                modifier = Modifier.weight(1f).testTag("session_end"),
            )
        }
    }
}

private val RING_MAX_SIZE = 320.dp
private const val READOUT_WIDTH_FRACTION = 0.86f

private data class Readout(
    val main: String,
    val caption: String?,
)

@Composable
private fun readoutFor(model: SessionScreenModel): Readout {
    val main =
        when (model.phase) {
            SessionPhase.COUNT -> stringResource(R.string.session_count_readout, model.currentCount, model.targetCount)
            SessionPhase.OPEN_PAST_HORIZON -> stringResource(R.string.session_past_readout, DurationFormatter.formatCountUp(model.pastHorizonMs))
            else -> DurationFormatter.formatCountdown(model.remainingMs)
        }
    val caption =
        when {
            model.isPaused -> stringResource(R.string.session_paused)

            model.arriving -> stringResource(R.string.session_arrival)

            model.phase == SessionPhase.PREPARING -> stringResource(R.string.session_preparing)

            model.phase == SessionPhase.COUNT -> pluralStringResource(R.plurals.session_breaths_word, model.targetCount)

            model.phase == SessionPhase.OPEN_BEFORE_HORIZON -> stringResource(R.string.session_open_until)

            model.phase == SessionPhase.OPEN_PAST_HORIZON ->
                stringResource(R.string.session_open_past, DurationFormatter.formatCountUp(model.minimumMs))

            else -> null
        }
    return Readout(main, caption)
}
