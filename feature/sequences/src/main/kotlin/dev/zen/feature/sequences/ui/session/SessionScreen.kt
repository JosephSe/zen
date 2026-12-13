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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.DurationFormatter
import dev.zen.core.designsystem.component.ApertureSpec
import dev.zen.core.designsystem.component.HoldToConfirmButton
import dev.zen.core.designsystem.component.ImmersiveModeEffect
import dev.zen.core.designsystem.component.KeepScreenOnEffect
import dev.zen.core.designsystem.component.ScreenBrightnessEffect
import dev.zen.core.designsystem.component.SessionAperture
import dev.zen.core.designsystem.component.ZeroPhotonVeil
import dev.zen.core.designsystem.component.hiddenUnderVeil
import dev.zen.core.designsystem.component.immersiveSafe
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
            onSkip = viewModel::skip,
            onEnd = viewModel::end,
            onCountTap = viewModel::countTap,
            onHoldStart = viewModel::onHoldStart,
            onHoldCancel = viewModel::onHoldCancel,
            mutedOutput = state.mutedOutput,
        )
    } else {
        Box(Modifier.fillMaxSize().background(Color.Black))
    }
}

/**
 * Eyes-closed session canvas (plan §4.5). Count stages count a breath per tap anywhere; other
 * stages wake the dim controls. After [veilDelayMs] without a touch the Zero-Photon veil falls
 * (true `#000000`, brightness 0.01); in a Count stage a tap on the veil still counts without lifting
 * it, and a long press brings the controls back. Skip and End need a 1.5 s hold, so no dialogs.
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
) {
    var veiled by remember { mutableStateOf(false) }
    var wakeCount by remember { mutableIntStateOf(0) }
    var touching by remember { mutableStateOf(false) }
    val veilAllowed = veilEnabled && !model.isPaused
    val delayMs = veilDelayMs(model.phase, dimAfterSeconds)

    LaunchedEffect(wakeCount, veilAllowed, delayMs, touching) {
        if (!veilAllowed) {
            veiled = false
            return@LaunchedEffect
        }
        // A stage change under the veil keeps it down; only a touch lifts it. A finger on the lit
        // screen (a hold on Skip or End) stops the countdown until it lifts.
        if (veiled || touching) return@LaunchedEffect
        delay(delayMs)
        veiled = true
    }
    val wake: () -> Unit = {
        veiled = false
        wakeCount += 1
    }
    ScreenBrightnessEffect(dimmed = veiled)
    // An edge swipe in the dark must not drop to a lit screen: a sit is left only through End.
    BackHandler {}

    val readout = readoutFor(model)
    val countLabel = stringResource(R.string.session_cd_count_breath)
    val wakeLabel = stringResource(R.string.session_cd_show_controls)
    val countHint = stringResource(R.string.session_count_hint)

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).onTouchChange { touching = it }) {
        Box(
            modifier =
            Modifier
                .fillMaxSize()
                .hiddenUnderVeil(veiled)
                .testTag("session_canvas")
                .semantics { contentDescription = if (model.acceptsCountTaps) countHint else wakeLabel }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = if (model.acceptsCountTaps) countLabel else wakeLabel,
                    onLongClick = wake,
                    onClick = {
                        if (model.acceptsCountTaps) onCountTap()
                        wake()
                    },
                ),
        )

        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .hiddenUnderVeil(veiled)
                .windowInsetsPadding(WindowInsets.immersiveSafe)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            SessionHeader(model, mutedOutput)
            val apertureSpec =
                when {
                    model.isRepeatStage ->
                        ApertureSpec.Repeat(
                            stepProgress = model.stageProgress,
                            isBreak = model.repeatStepName == "Break",
                        )

                    model.phase == SessionPhase.COUNT ->
                        ApertureSpec.Count(
                            current = model.currentCount,
                            target = model.targetCount,
                            waveElevation = model.waveElevation,
                        )

                    model.phase == SessionPhase.OPEN_BEFORE_HORIZON || model.phase == SessionPhase.OPEN_PAST_HORIZON ->
                        ApertureSpec.OpenHorizon(
                            minimumProgress = model.stageProgress,
                            horizonReached = model.phase == SessionPhase.OPEN_PAST_HORIZON,
                        )

                    else ->
                        ApertureSpec.Timed(
                            progress = model.stageProgress,
                            waveElevation = model.waveElevation,
                        )
                }

            SessionAperture(
                spec = apertureSpec,
                dimmed = model.isPaused,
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
                    if (model.isRepeatStage) {
                        Text(
                            text = model.repeatStepName.orEmpty(),
                            style = ZenTheme.typographyTokens.sanctumTitle,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("session_repeat_step"),
                        )
                        Text(
                            text = model.repeatRoundLabel.orEmpty(),
                            style = ZenTheme.typographyTokens.secondaryReadable,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("session_repeat_round"),
                        )
                    }
                    FittedReadout(
                        text = readout.main,
                        style = if (model.phase == SessionPhase.COUNT) ZenTheme.typographyTokens.countReadout else ZenTheme.typographyTokens.timerHero,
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
            if (model.phase == SessionPhase.COUNT) {
                Text(
                    text = stringResource(R.string.session_count_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            SessionControls(
                isPaused = model.isPaused,
                onTogglePause = onTogglePause,
                onSkip = onSkip,
                onEnd = onEnd,
                onHoldStart = onHoldStart,
                onHoldCancel = onHoldCancel,
            )
        }

        ZeroPhotonVeil(
            visible = veiled,
            onTap = { if (model.acceptsCountTaps) onCountTap() else wake() },
            onLongPress = wake,
            onTapLabel = if (model.acceptsCountTaps) countLabel else wakeLabel,
            onLongPressLabel = wakeLabel,
        ) { contentColor ->
            FittedReadout(
                text = readout.main,
                style = ZenTheme.typographyTokens.timerMedium,
                color = contentColor,
                modifier = Modifier.fillMaxWidth(READOUT_WIDTH_FRACTION),
            )
        }
    }
}

/** Reports whether any finger is on this layout or its children, without consuming anything. */
private fun Modifier.onTouchChange(onChange: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        onChange(true)
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
        } finally {
            onChange(false)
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
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (model.stageIndex >= 0) {
            val name = model.stageName.ifBlank { stringResource(R.string.session_stage_fallback, model.stageIndex + 1) }
            Text(
                text = stringResource(R.string.session_stage_of, name, model.stageIndex + 1, model.stageCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    isPaused: Boolean,
    onTogglePause: () -> Unit,
    onSkip: () -> Unit,
    onEnd: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldCancel: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            onClick = onTogglePause,
            modifier = Modifier.zenMinTouchTarget().testTag("session_pause"),
        ) {
            Text(stringResource(if (isPaused) R.string.session_action_resume else R.string.session_action_pause))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HoldToConfirmButton(
                label = stringResource(R.string.session_hold_skip),
                onConfirm = onSkip,
                onHoldStart = onHoldStart,
                onHoldCancel = onHoldCancel,
                modifier = Modifier.weight(1f).testTag("session_skip"),
            )
            HoldToConfirmButton(
                label = stringResource(R.string.session_hold_end),
                onConfirm = onEnd,
                onHoldStart = onHoldStart,
                onHoldCancel = onHoldCancel,
                modifier = Modifier.weight(1f).testTag("session_end"),
            )
        }
    }
}

private val RING_MAX_SIZE = 280.dp
private const val READOUT_WIDTH_FRACTION = 0.74f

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

            model.phase == SessionPhase.PREPARING -> stringResource(R.string.session_preparing)

            model.phase == SessionPhase.COUNT -> pluralStringResource(R.plurals.session_breaths_word, model.targetCount)

            model.phase == SessionPhase.OPEN_BEFORE_HORIZON -> stringResource(R.string.session_open_until)

            model.phase == SessionPhase.OPEN_PAST_HORIZON ->
                stringResource(R.string.session_open_past, DurationFormatter.formatCountUp(model.minimumMs))

            else -> null
        }
    return Readout(main, caption)
}
