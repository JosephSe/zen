package dev.zen.feature.liminal.ui.night

import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.BlindInputAction
import dev.zen.core.common.BlindInputMode
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.common.ThemeMode
import dev.zen.core.designsystem.component.FaceDownEffect
import dev.zen.core.designsystem.component.HoldToConfirmButton
import dev.zen.core.designsystem.component.ImmersiveModeEffect
import dev.zen.core.designsystem.component.KeepScreenOnEffect
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.PracticeTitle
import dev.zen.core.designsystem.component.ScreenBrightnessEffect
import dev.zen.core.designsystem.component.blindInputSurface
import dev.zen.core.designsystem.component.immersiveSafe
import dev.zen.core.designsystem.component.rememberBlindInputController
import dev.zen.core.designsystem.component.trackRevealContact
import dev.zen.core.designsystem.theme.NightSafeAccent
import dev.zen.core.designsystem.theme.NightSafePrimaryText
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.ReturnAction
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
        onGlyph = viewModel::glyph,
        onQuiet = viewModel::setQuiet,
        onReturn = viewModel::returnAction,
        onEnd = viewModel::end,
        onOpenSummary = onOpenSummary,
        onHoldStart = viewModel::onHoldStart,
        onHoldCancel = viewModel::onHoldCancel,
        onMemoStart = viewModel::startMemo,
        onMemoStop = viewModel::stopMemo,
    )
}

/**
 * The overnight screen (plan 0002 §6, updated for plan 0004 §2.3, §3.2, §6.4, U3.1):
 * `#000000` + closed Night-safe amber. After the initial 4 s orientation line fades, **zero**
 * app-owned pixels stay lit and no periodic timer runs. A single-finger 900 ms hold (or named
 * accessibility action) reveals End (1.5 s hold, gated on finger release) and Return to darkness;
 * hidden controls leave the semantics tree completely while black.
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
    onReturn: (ReturnAction) -> Unit = {},
    onGlyph: (PhenomenonTag) -> Unit = {},
    onQuiet: (Boolean) -> Unit = {},
) {
    ZenTheme(themeMode = ThemeMode.NIGHT_AMBER) {
        KeepScreenOnEffect(model != null && !model.isFinished)
        ScreenBrightnessEffect(dimmed = true)
        // An edge swipe in the dark must not drop to a lit screen: a night is left only through End.
        BackHandler(enabled = model != null && !model.isFinished) {}
        Box(modifier = modifier.fillMaxSize().background(Color.Black).testTag("night_screen")) {
            when {
                model == null -> Unit
                model.phase == NightPhase.CONDITIONING && !model.quiet -> ConditioningContent(model, onEnd, onHoldStart, onHoldCancel, onQuiet = onQuiet)
                model.isFinished -> NightComplete(onOpenSummary)
                else -> NightContent(model, onTap, onEnd, onHoldStart, onHoldCancel, onMemoStart, onMemoStop, onReturn, onGlyph, onQuiet)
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
    onReturn: (ReturnAction) -> Unit,
    onGlyph: (PhenomenonTag) -> Unit,
    onQuiet: (Boolean) -> Unit,
) {
    val waking = model.phase == NightPhase.WBTB_WAKE && !model.quiet
    val tapLabel = stringResource(if (waking) R.string.night_tap_wake else R.string.night_tap_bookmark)
    val showControlsLabel = stringResource(R.string.night_show_controls)
    val memoLabel = stringResource(if (model.recordingMemo) R.string.night_memo_stop else R.string.night_memo_start)
    val recordingStatus = stringResource(R.string.night_memo_recording)
    val memoAction = if (model.recordingMemo) onMemoStop else onMemoStart
    val voiceEnabled = model.voiceRecall && !waking
    val mode = if (waking) BlindInputMode.NIGHT_WBTB_WAKE else BlindInputMode.NIGHT_ACTIVE

    val currentOnTap by rememberUpdatedState(onTap)
    val currentMemoStart by rememberUpdatedState(onMemoStart)
    val currentMemoStop by rememberUpdatedState(onMemoStop)

    var witnessing by remember { mutableStateOf(false) }
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    var exploration by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener {
            exploration = it
            if (it) witnessing = false
        }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    val canLabel = !waking && !model.recordingMemo
    val blindController =
        rememberBlindInputController(
            mode = mode,
            voiceEnabled = voiceEnabled,
            onGlyph = if (model.glyphs && !exploration && !model.recordingMemo) onGlyph else null,
        ) { action ->
            when (action) {
                BlindInputAction.NIGHT_BOOKMARK, BlindInputAction.NIGHT_WAKE_ACK -> currentOnTap()

                BlindInputAction.START_MEMO -> currentMemoStart()

                BlindInputAction.STOP_MEMO -> currentMemoStop()

                BlindInputAction.REVEAL_CONTROLS,
                BlindInputAction.HIDE_CONTROLS,
                BlindInputAction.COUNT_TAP,
                BlindInputAction.WHISPER,
                BlindInputAction.NONE,
                -> Unit
            }
        }
    FaceDownEffect(active = true) { blindController.setShielded(it) }
    val blindState = blindController.state
    // Stop the current candidate on reveal. Spend another block only once an action is
    // selected or the user has put the controls away.
    var resumeOnHide by remember { mutableStateOf(false) }
    LaunchedEffect(blindState.revealed) {
        if (blindState.revealed && model.hasAnchor && model.phase in setOf(NightPhase.REM_WINDOWS, NightPhase.OBSERVING_RETURN)) {
            resumeOnHide = true
            onReturn(ReturnAction.REVEAL)
        } else if (!blindState.revealed && resumeOnHide && !witnessing) {
            resumeOnHide = false
            onReturn(ReturnAction.INPUT)
        }
    }
    if (witnessing && model.returnOptions && !exploration && !model.recordingMemo) {
        ReturnWitness(fullScreen = true) { accepted ->
            witnessing = false
            if (accepted) {
                onReturn(ReturnAction.RECORD)
            } else if (resumeOnHide) {
                onReturn(ReturnAction.INPUT)
            }
            resumeOnHide = false
        }
        return
    }

    // Status disappears after 4 s with zero drifting pixel or periodic frame invalidation afterwards.
    var initialStatusVisible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(INITIAL_STATUS_VISIBLE_MS)
        initialStatusVisible = false
    }

    // A memo started from TalkBack has no fingers to lift: leaving the screen or the app ends it.
    if (model.voiceRecall) {
        DisposableEffect(Unit) { onDispose { currentMemoStop() } }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { currentMemoStop() }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // BlindField stays mounted while revealed only so an in-progress reveal hold sees its pointer-up;
        // semantics are active strictly while black, and hidden controls are not in the tree at all.
        Box(
            modifier =
            Modifier
                .fillMaxSize()
                .blindInputSurface(blindController)
                .then(
                    if (!blindState.revealed) {
                        Modifier
                            .testTag("night_tap_area")
                            .semantics {
                                onClick(label = tapLabel) {
                                    currentOnTap()
                                    true
                                }
                                if (model.recordingMemo) {
                                    stateDescription = recordingStatus
                                }
                                customActions =
                                    buildList {
                                        if (!model.quiet && !model.captureOnly) {
                                            add(
                                                CustomAccessibilityAction("Quiet until morning") {
                                                    onQuiet(true)
                                                    true
                                                },
                                            )
                                        }
                                        if (canLabel) {
                                            PhenomenonTag.entries.forEach { tag ->
                                                add(
                                                    CustomAccessibilityAction("Mark ${tag.label}") {
                                                        onGlyph(tag)
                                                        true
                                                    },
                                                )
                                            }
                                        }
                                        if (model.returnOptions && !model.recordingMemo) {
                                            returnActions.forEach { (label, action) ->
                                                add(
                                                    CustomAccessibilityAction(label) {
                                                        onReturn(action)
                                                        true
                                                    },
                                                )
                                            }
                                        }
                                        add(
                                            CustomAccessibilityAction(showControlsLabel) {
                                                blindController.showControls()
                                                true
                                            },
                                        )
                                        if (voiceEnabled || model.recordingMemo) {
                                            add(
                                                CustomAccessibilityAction(memoLabel) {
                                                    memoAction()
                                                    true
                                                },
                                            )
                                        }
                                    }
                            }
                    } else {
                        Modifier
                    },
                ),
        )

        if (!blindState.revealed && initialStatusVisible && !model.recordingMemo) {
            Box(
                modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.immersiveSafe)
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                NightStatusText(model)
            }
        }

        if (blindState.revealed) {
            Column(
                modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .trackRevealContact(blindController)
                    .onFocusChanged { blindController.updateRevealAccessibilityFocused(it.hasFocus) }
                    .windowInsetsPadding(WindowInsets.immersiveSafe)
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    NightStatusText(model)
                }
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!blindState.awaitingReleaseAfterReveal) QuietAction(model, onQuiet)
                    if (model.captureFailed) Text("A bookmark could not be saved.")
                    if (canLabel && !blindState.awaitingReleaseAfterReveal) {
                        PhenomenonTag.entries.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth()) {
                                pair.forEach { tag ->
                                    OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                                        resumeOnHide = false
                                        blindController.hideControls()
                                        onGlyph(tag)
                                    }) { Text(tag.label) }
                                }
                            }
                        }
                    }
                    if (model.returnOptions && !model.recordingMemo && !blindState.awaitingReleaseAfterReveal) {
                        returnActions.forEach { (label, action) ->
                            OutlinedButton(onClick = {
                                resumeOnHide = false
                                blindController.hideControls()
                                onReturn(action)
                            }) {
                                Text(label, color = NightSafePrimaryText)
                            }
                        }
                        if (model.witness && !exploration) {
                            OutlinedButton(onClick = {
                                blindController.hideControls()
                                witnessing = true
                            }) {
                                Text("Rest a finger", color = NightSafePrimaryText)
                            }
                        }
                    }
                    HoldToConfirmButton(
                        shape = RoundedCornerShape(50),
                        label = stringResource(R.string.night_hold_end),
                        onConfirm = onEnd,
                        enabled = !blindState.awaitingReleaseAfterReveal,
                        onHoldStart = {
                            blindController.noteRevealInteraction()
                            onHoldStart()
                        },
                        onHoldCancel = {
                            blindController.noteRevealInteraction()
                            onHoldCancel()
                        },
                        containerColor = Color.Black,
                        contentColor = NightSafePrimaryText,
                        progressColor = NightSafeAccent,
                        modifier = Modifier.fillMaxWidth().testTag("night_end"),
                    )
                    OutlinedButton(
                        onClick = { blindController.hideControls() },
                        border = BorderStroke(1.dp, NightSafeAccent),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = NightSafePrimaryText, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth().zenMinTouchTarget(56.dp).testTag("night_return_darkness"),
                    ) {
                        Text(stringResource(R.string.night_return_darkness))
                    }
                }
            }
        }
    }
}

@Composable
private fun NightStatusText(model: NightScreenModel) {
    val phase = stringResource(
        if (model.recordingMemo) {
            R.string.night_memo_recording
        } else if (model.returnOptions && model.phase == NightPhase.WBTB_BRIDGE) {
            R.string.night_quiet_bridge
        } else {
            phaseLabel(model.phase)
        },
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = when {
                model.recordingMemo -> phase
                model.captureOnly -> "Silent night · Bookmarks only"
                model.quiet -> "Quiet until morning"
                else -> phase
            },
            style = PracticeHeading,
            color = NightSafePrimaryText,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("night_status"),
        )
        if (!model.recordingMemo && !model.captureOnly && !model.quiet && model.nextCueWall != null) {
            val time = android.text.format.DateFormat.getTimeFormat(LocalContext.current)
            Text(
                "Next planned sound · ${time.format(java.util.Date(model.nextCueWall))}",
                color = NightSafePrimaryText,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (model.bookmarks > 0 && !model.recordingMemo) {
            Text(
                text = pluralStringResource(R.plurals.night_bookmarks, model.bookmarks, model.bookmarks),
                style = PracticeTitle,
                color = NightSafePrimaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("night_bookmark_total"),
            )
        }
    }
}

@Composable
private fun NightComplete(onOpenSummary: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.immersiveSafe).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(R.string.night_phase_finished),
            style = PracticeTitle,
            color = NightSafePrimaryText,
            modifier = Modifier.testTag("night_complete"),
        )
        PracticeButton(
            label = stringResource(R.string.night_open_summary),
            onClick = onOpenSummary,
            modifier = Modifier.fillMaxWidth().testTag("night_open_summary"),
        )
    }
}

internal fun phaseLabel(phase: NightPhase): Int = when (phase) {
    NightPhase.CONDITIONING -> R.string.night_phase_conditioning
    NightPhase.SILENCE_GATE -> R.string.night_screen_sleeping
    NightPhase.WBTB_WAKE -> R.string.night_phase_wake
    NightPhase.OBSERVING_RETURN -> R.string.night_observing_return
    NightPhase.WBTB_BRIDGE -> R.string.night_screen_bridge
    NightPhase.REM_WINDOWS -> R.string.night_screen_sleeping
    NightPhase.FINISHED -> R.string.night_phase_finished
}

private const val INITIAL_STATUS_VISIBLE_MS = 4_000L

private val returnActions = listOf(
    "Begin quiet observation" to ReturnAction.BEGIN,
    "Record return time" to ReturnAction.RECORD,
    "Start manual timer now" to ReturnAction.MANUAL_TIMER,
    "Use preset tonight" to ReturnAction.PRESET,
)

internal fun validContact(duration: Long) = duration in 2000L until 90_000L

@Composable
internal fun ReturnWitness(fullScreen: Boolean = false, done: (Boolean) -> Unit) {
    val finish by rememberUpdatedState(done)
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    LaunchedEffect(Unit) {
        delay(90_000)
        finish(false)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { finish(false) }
    var touching by remember { mutableStateOf(false) }
    Box(
        modifier = (if (fullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().heightIn(min = 120.dp)).background(Color.Black)
            .testTag("return_contact")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    touching = true
                    var single = true
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size != 1 || event.changes.any { it.isConsumed || it.id != down.id }) single = false
                        val up = event.changes.firstOrNull { it.id == down.id && !it.pressed }
                        event.changes.forEach { it.consume() }
                        if (up != null) {
                            finish(single && manager?.isTouchExplorationEnabled != true && validContact(up.uptimeMillis - down.uptimeMillis))
                            break
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (!touching) Text("Rest a finger for 2 seconds, then let go comfortably", color = NightSafePrimaryText)
    }
}

@Composable internal fun QuietAction(model: NightScreenModel, change: (Boolean) -> Unit) {
    if (model.captureOnly) {
        Text("Capture only")
        return
    }
    var confirm by remember(model.quiet) { mutableStateOf(false) }
    if (model.quietFailed) {
        Text("Quiet is active but could not be saved. It may not survive a restart.")
    } else if (model.quiet) {
        Text("Quiet until morning · Capture is on")
    }
    OutlinedButton(onClick = {
        if (!model.quiet) {
            change(true)
        } else if (confirm) {
            change(false)
        } else {
            confirm = true
        }
    }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("night_quiet")) {
        Text(
            when {
                !model.quiet -> "Quiet until morning"
                confirm -> "Confirm resume"
                else -> "Resume experimental cues"
            },
        )
    }
}
