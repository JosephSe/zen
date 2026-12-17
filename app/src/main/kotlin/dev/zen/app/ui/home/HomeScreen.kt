package dev.zen.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.app.R
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.DurationFormatter
import dev.zen.core.common.LightPolicy
import dev.zen.core.common.ReadinessAction
import dev.zen.core.common.ReadinessException
import dev.zen.core.common.ReadinessSeverity
import dev.zen.core.common.SanctumFace
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.designsystem.component.HoldToConfirmButton
import dev.zen.core.designsystem.component.InstrumentAxis
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.PrimaryAction
import dev.zen.core.designsystem.component.QuietHeader
import dev.zen.core.designsystem.component.SequenceScore
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.domain.CalibrationMatch
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.toScoreItems
import dev.zen.feature.sequences.domain.truthfulSummaryLabel
import kotlin.math.abs

@Composable
fun HomeRouteScreen(
    viewModel: HomeViewModel,
    featureEntries: Set<FeatureEntry>,
    onFeatureClick: (FeatureEntry) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit = { _, _ -> },
    onOpenSequenceEditor: (SequenceId) -> Unit = {},
    onOpenStudio: () -> Unit = {},
    onOpenJournal: () -> Unit = {},
    onOpenNightSetup: () -> Unit = {},
    onOpenNight: () -> Unit = {},
    onOpenCalibration: (Long) -> Unit = {},
    onReleaseNightSafeLatch: () -> Unit = {},
    onKeepRecall: (Long) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") embeddedInShell: Boolean = false,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sortedEntries = remember(featureEntries) { featureEntries.sortedBy { it.order } }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshDiagnostics()
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.stopTotemPreview() }
    }

    SanctumScreen(
        uiState = uiState,
        featureEntries = sortedEntries,
        onFeatureClick = onFeatureClick,
        onSelectFace = viewModel::selectFace,
        onReturnToActiveSession = onReturnToActiveSession,
        onOpenSettings = onOpenSettings,
        onStartSequence = onStartSequence,
        onOpenSequenceEditor = onOpenSequenceEditor,
        onOpenStudio = onOpenStudio,
        onOpenJournal = onOpenJournal,
        onOpenNightSetup = onOpenNightSetup,
        onArmTonight = { viewModel.armTonight(onArmed = onOpenNight) },
        onHoldStart = viewModel::onHoldStart,
        onHoldCancel = viewModel::onHoldCancel,
        onOpenCalibration = onOpenCalibration,
        onReleaseNightSafeLatch = onReleaseNightSafeLatch,
        onKeepRecall = onKeepRecall,
        modifier = modifier,
    )
}

/** Standalone entry point preserved for legacy HomeScreen unit tests. */
@Composable
fun HomeScreen(
    featureEntries: List<FeatureEntry>,
    activePractice: ActivePracticeType,
    onFeatureClick: (FeatureEntry) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SanctumScreen(
        uiState = HomeUiState(activePractice = activePractice, faceResolved = true),
        featureEntries = featureEntries,
        onFeatureClick = onFeatureClick,
        onSelectFace = {},
        onReturnToActiveSession = onReturnToActiveSession,
        onOpenSettings = onOpenSettings,
        onStartSequence = { _, _ -> },
        onOpenSequenceEditor = {},
        onOpenStudio = {},
        onOpenJournal = {},
        onOpenNightSetup = {},
        onArmTonight = {},
        onHoldStart = {},
        onHoldCancel = {},
        onOpenCalibration = {},
        onReleaseNightSafeLatch = {},
        modifier = modifier,
    )
}

/**
 * Sanctum — Zen's stable entry surface (plan 0004 §2.1, §6.1, §6.2, U2.1).
 *
 * Hierarchy: `QuietHeader → SanctumFaceSelector → ActivePractice? → FaceContent → DoorRow`.
 * Healthy diagnostics, redundant Mala cards, and persistent offline badges are absent.
 */
@Composable
fun SanctumScreen(
    uiState: HomeUiState,
    featureEntries: List<FeatureEntry>,
    onFeatureClick: (FeatureEntry) -> Unit,
    onSelectFace: (SanctumFace) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit,
    onOpenSequenceEditor: (SequenceId) -> Unit,
    onOpenStudio: () -> Unit,
    onOpenJournal: () -> Unit,
    onOpenNightSetup: () -> Unit,
    onArmTonight: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldCancel: () -> Unit,
    onOpenCalibration: (Long) -> Unit,
    onReleaseNightSafeLatch: () -> Unit,
    onKeepRecall: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val sortedEntries = remember(featureEntries) { featureEntries.sortedBy { it.order } }
    var selectedDepth by rememberSaveable { mutableStateOf(SadhanaDepth.DAILY) }
    val spacing = ZenTheme.spacing
    val isNightSafe = ZenTheme.lightPolicy == LightPolicy.NIGHT_SAFE

    Scaffold(
        modifier = modifier.fillMaxSize().testTag("sanctum_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            QuietHeader(
                title = stringResource(R.string.home_title),
                actionLabel = stringResource(R.string.sanctum_instrument_action),
                onActionClick = onOpenSettings,
                actionTestTag = "home_settings_button",
            )
        },
        bottomBar = {
            SanctumDoorRow(
                onOpenStudio = onOpenStudio,
                onOpenJournal = onOpenJournal,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).testTag("sanctum_scroll"),
            contentPadding = PaddingValues(horizontal = spacing.pageGutter, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            val recallId = uiState.unfinishedRecallNightId
            if (recallId != null) {
                item(key = "keep_recall") {
                    TextButton(
                        onClick = { onKeepRecall(recallId) },
                        modifier = Modifier.testTag("sanctum_keep_recall").zenMinTouchTarget(),
                    ) {
                        Text(stringResource(R.string.sanctum_keep_recall))
                    }
                }
            }
            // Active practice takes precedence if the user escaped back to Sanctum while running.
            if (uiState.activePractice != ActivePracticeType.NONE) {
                item(key = "active_banner") {
                    ActivePracticeReturnRow(
                        activePractice = uiState.activePractice,
                        sanctum = uiState.activeSanctum,
                        onReturn = { onReturnToActiveSession(uiState.activePractice) },
                    )
                }
            }

            val hasSanctumContent = uiState.primarySequence != null || uiState.liminalSummary != null || sortedEntries.isEmpty()
            if (hasSanctumContent) {
                // Explicit 2-position face selector: Sit | Tonight (56 dp, tap + gated horizontal swipe).
                item(key = "face_selector") {
                    SanctumFaceSelector(
                        selected = uiState.selectedFace,
                        onSelect = onSelectFace,
                    )
                }

                when (uiState.selectedFace) {
                    SanctumFace.SIT -> {
                        item(key = "sit_face") {
                            SitSanctumFace(
                                uiState = uiState,
                                selectedDepth = selectedDepth,
                                onSelectDepth = { selectedDepth = it },
                                onBegin = { id -> onStartSequence(id, selectedDepth) },
                                onAdjustPractice = onOpenSequenceEditor,
                                onChoosePractice = onOpenStudio,
                                onExceptionAction = { action ->
                                    when (action) {
                                        ReadinessAction.FIX_EXACT_ALARMS,
                                        ReadinessAction.FIX_AUDIO_VOLUME,
                                        ReadinessAction.OPEN_INSTRUMENT,
                                        -> onOpenSettings()

                                        ReadinessAction.RECALIBRATE_FLOOR ->
                                            uiState.liminalSummary?.let { onOpenCalibration(it.profileId) } ?: onOpenNightSetup()

                                        ReadinessAction.REVIEW_TONIGHT -> onOpenNightSetup()
                                    }
                                },
                            )
                        }
                    }

                    SanctumFace.TONIGHT -> {
                        item(key = "tonight_face") {
                            TonightSanctumFace(
                                uiState = uiState,
                                onArmTonight = onArmTonight,
                                onHoldStart = onHoldStart,
                                onHoldCancel = onHoldCancel,
                                onReviewTonight = onOpenNightSetup,
                                onExceptionAction = { action ->
                                    when (action) {
                                        ReadinessAction.FIX_EXACT_ALARMS,
                                        ReadinessAction.FIX_AUDIO_VOLUME,
                                        ReadinessAction.OPEN_INSTRUMENT,
                                        -> onOpenSettings()

                                        ReadinessAction.RECALIBRATE_FLOOR ->
                                            uiState.liminalSummary?.let { onOpenCalibration(it.profileId) } ?: onOpenNightSetup()

                                        ReadinessAction.REVIEW_TONIGHT -> onOpenNightSetup()
                                    }
                                },
                            )
                        }
                    }
                }
                if (isNightSafe && uiState.activePractice == ActivePracticeType.NONE) {
                    item(key = "use_daytime_light") {
                        TextButton(
                            onClick = onReleaseNightSafeLatch,
                            modifier = Modifier.zenMinTouchTarget().testTag("sanctum_use_daytime_light"),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_use_daytime_light),
                                style = ZenTheme.typographyTokens.instrumentLabel,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            } else {
                // Standalone fallback when tests render HomeScreen directly with custom FeatureEntries.
                items(items = sortedEntries, key = { it.id }) { entry ->
                    FeatureEntryRow(entry = entry, onClick = { onFeatureClick(entry) })
                }
            }
        }
    }
}

/**
 * 56 dp segmented Sit | Tonight selector (plan 0004 §2.1).
 *
 * Switches on tap, or via an optional horizontal swipe starting strictly inside this control
 * (`>= 48 dp` horizontal travel and `|dx| >= 1.5 * |dy|`). Whole-page swipe is intentionally absent.
 */
@Composable
fun SanctumFaceSelector(
    selected: SanctumFace,
    onSelect: (SanctumFace) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val minSwipePx = with(density) { 48.dp.toPx() }
    val largeFont = isLargeFontScale()

    Surface(
        modifier =
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .pointerInput(selected, minSwipePx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = down.position
                    var end = start
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        end = change.position
                    } while (event.changes.any { it.pressed })
                    val dx = end.x - start.x
                    val dy = end.y - start.y
                    if (abs(dx) >= minSwipePx && abs(dx) >= 1.5f * abs(dy)) {
                        val target = if (dx < 0f) SanctumFace.TONIGHT else SanctumFace.SIT
                        if (target != selected) onSelect(target)
                    }
                }
            }
            .testTag("sanctum_face_selector"),
        shape = RoundedCornerShape(10.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, ZenTheme.colors.hairline),
    ) {
        val content: @Composable () -> Unit = {
            SanctumFace.entries.forEach { face ->
                val isSelected = face == selected
                val label =
                    stringResource(
                        when (face) {
                            SanctumFace.SIT -> R.string.sanctum_face_sit
                            SanctumFace.TONIGHT -> R.string.sanctum_face_tonight
                        },
                    )
                Surface(
                    modifier =
                    Modifier
                        .then(if (largeFont) Modifier.fillMaxWidth() else Modifier)
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            onClick = { onSelect(face) },
                        )
                        .semantics { this.selected = isSelected }
                        .testTag("sanctum_face_${face.name}"),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    tonalElevation = 0.dp,
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            color =
                            if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (largeFont) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(4.dp).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                content()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(4.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SanctumFace.entries.forEach { face ->
                    val isSelected = face == selected
                    val label =
                        stringResource(
                            when (face) {
                                SanctumFace.SIT -> R.string.sanctum_face_sit
                                SanctumFace.TONIGHT -> R.string.sanctum_face_tonight
                            },
                        )
                    Surface(
                        modifier =
                        Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                onClick = { onSelect(face) },
                            )
                            .semantics { this.selected = isSelected }
                            .testTag("sanctum_face_${face.name}"),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        tonalElevation = 0.dp,
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium,
                                color =
                                if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SitSanctumFace(
    uiState: HomeUiState,
    selectedDepth: SadhanaDepth,
    onSelectDepth: (SadhanaDepth) -> Unit,
    onBegin: (SequenceId) -> Unit,
    onAdjustPractice: (SequenceId) -> Unit,
    onChoosePractice: () -> Unit,
    onExceptionAction: (ReadinessAction) -> Unit,
) {
    val sequenceUi = uiState.primarySequence
    if (sequenceUi == null) {
        Column(
            modifier = Modifier.fillMaxWidth().testTag("sanctum_sit_empty"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.sanctum_choose_practice),
                style = ZenTheme.typographyTokens.sanctumTitle,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.sanctum_choose_practice_body),
                style = ZenTheme.typographyTokens.secondaryReadable,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PrimaryAction(
                text = stringResource(R.string.sanctum_choose_practice),
                onClick = onChoosePractice,
                modifier = Modifier.fillMaxWidth().testTag("sanctum_choose_practice"),
            )
        }
        return
    }

    val scaledPreview = remember(sequenceUi.sequence, selectedDepth) {
        SadhanaScaler.scale(sequenceUi.sequence, selectedDepth)
    }
    val unchangedNote = stringResource(R.string.sanctum_repeat_unchanged)
    val scoreItems = remember(sequenceUi.sequence, selectedDepth, unchangedNote) {
        sequenceUi.sequence.toScoreItems(depth = selectedDepth, unchangedRepeatNote = unchangedNote)
    }
    val truthfulSummary = remember(scaledPreview) { scaledPreview.truthfulSummaryLabel() }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("sanctum_sit_face"),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.sanctum_your_practice),
                style = ZenTheme.typographyTokens.instrumentLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = sequenceUi.name.ifBlank { stringResource(R.string.hub_default_sadhana_name) },
                style = ZenTheme.typographyTokens.sanctumTitle,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testTag("sanctum_pinned_title"),
            )
            Text(
                text = truthfulSummary,
                style = ZenTheme.typographyTokens.secondaryReadable,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("sanctum_truthful_summary"),
            )
        }

        SequenceScore(items = scoreItems)

        DepthStopsRow(
            selected = selectedDepth,
            onSelect = onSelectDepth,
        )

        // Exception-only readiness: absent when healthy (plan 0004 §6.1).
        if (uiState.sitExceptions.isNotEmpty()) {
            ReadinessExceptionsBlock(
                exceptions = uiState.sitExceptions,
                onAction = onExceptionAction,
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryAction(
                text = stringResource(R.string.sanctum_begin),
                onClick = { onBegin(sequenceUi.id) },
                enabled = uiState.canStartSit,
                modifier = Modifier.fillMaxWidth().testTag("sanctum_begin"),
            )
            TextButton(
                onClick = { onAdjustPractice(sequenceUi.id) },
                modifier = Modifier.zenMinTouchTarget().testTag("sanctum_adjust_practice"),
            ) {
                Text(
                    text = stringResource(R.string.sanctum_adjust_practice),
                    style = ZenTheme.typographyTokens.instrumentLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TonightSanctumFace(
    uiState: HomeUiState,
    onArmTonight: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldCancel: () -> Unit,
    onReviewTonight: () -> Unit,
    onExceptionAction: (ReadinessAction) -> Unit,
) {
    val liminal = uiState.liminalSummary
    Column(
        modifier = Modifier.fillMaxWidth().testTag("sanctum_tonight_face"),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.sanctum_tonight_heading),
                style = ZenTheme.typographyTokens.instrumentLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text =
                stringResource(
                    if (liminal?.mode == LiminalMode.WBTB_CANWILD) {
                        R.string.sanctum_tonight_wbtb
                    } else {
                        R.string.sanctum_tonight_passive
                    },
                ),
                style = ZenTheme.typographyTokens.sanctumTitle,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        if (liminal != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (uiState.captureOnly) "Capture only · No scheduled sounds" else "Quick arm · Passive · ${if (uiState.nightConditioning) "4 conditioning sounds" else "No conditioning"} · ${uiState.nightPulses * 3} Ghost pulses max · %02d:%02d cutoff".format(uiState.cutoffMinute / 60, uiState.cutoffMinute % 60),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                val calibrationLine =
                    when (liminal.calibrationMatch) {
                        CalibrationMatch.Matched ->
                            stringResource(R.string.sanctum_tonight_calibrated, liminal.totemName, liminal.routeLabel)

                        CalibrationMatch.UnverifiedLegacy ->
                            stringResource(R.string.sanctum_tonight_unverified, liminal.totemName, liminal.routeLabel)

                        is CalibrationMatch.Mismatch ->
                            stringResource(R.string.sanctum_tonight_mismatch, liminal.routeLabel)
                    }
                Text(
                    text = calibrationLine,
                    style = ZenTheme.typographyTokens.secondaryReadable,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("sanctum_tonight_calibration_status"),
                )
            }
        }

        if (uiState.tonightExceptions.isNotEmpty()) {
            ReadinessExceptionsBlock(
                exceptions = uiState.tonightExceptions,
                onAction = onExceptionAction,
            )
        }

        uiState.armErrorMessage?.let { errorMsg ->
            Text(
                text = errorMsg,
                style = ZenTheme.typographyTokens.secondaryReadable,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("sanctum_arm_error"),
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HoldToConfirmButton(
                label = stringResource(R.string.sanctum_hold_to_arm),
                onConfirm = onArmTonight,
                enabled = uiState.canArmTonight,
                onHoldStart = onHoldStart,
                onHoldCancel = onHoldCancel,
                modifier = Modifier.fillMaxWidth().testTag("sanctum_arm_tonight"),
            )
            TextButton(
                onClick = onReviewTonight,
                modifier = Modifier.zenMinTouchTarget().testTag("sanctum_review_tonight"),
            ) {
                Text(
                    text = stringResource(R.string.sanctum_review_tonight),
                    style = ZenTheme.typographyTokens.instrumentLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DepthStopsRow(
    selected: SadhanaDepth,
    onSelect: (SadhanaDepth) -> Unit,
) {
    val largeFont = isLargeFontScale()
    val stopContent: @Composable (SadhanaDepth, Modifier) -> Unit = { depth, mod ->
        val isSelected = depth == selected
        val label =
            stringResource(
                when (depth) {
                    SadhanaDepth.SHORT -> R.string.sanctum_depth_short
                    SadhanaDepth.DAILY -> R.string.sanctum_depth_daily
                    SadhanaDepth.DEEP -> R.string.sanctum_depth_deep
                },
            )
        Surface(
            modifier =
            mod
                .defaultMinSize(minHeight = ZenTheme.spacing.minControlHeight)
                .clip(RoundedCornerShape(8.dp))
                .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(depth) })
                .semantics { this.selected = isSelected }
                .testTag("sanctum_depth_${depth.name}"),
            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
            tonalElevation = 0.dp,
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = ZenTheme.typographyTokens.instrumentLabel,
                    color =
                    if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
        }
    }

    if (largeFont) {
        Column(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SadhanaDepth.entries.forEach { depth -> stopContent(depth, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SadhanaDepth.entries.forEach { depth -> stopContent(depth, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun ReadinessExceptionsBlock(
    exceptions: List<ReadinessException>,
    onAction: (ReadinessAction) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("sanctum_readiness_exception"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InstrumentAxis()
        exceptions.forEach { ex ->
            val actionLabel =
                when (ex.action) {
                    ReadinessAction.RECALIBRATE_FLOOR -> stringResource(R.string.sanctum_recalibrate_action)
                    ReadinessAction.REVIEW_TONIGHT -> stringResource(R.string.sanctum_review_tonight)
                    else -> stringResource(R.string.sanctum_fix_action)
                }
            val textColor =
                if (ex.severity == ReadinessSeverity.BLOCKING) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = ex.message,
                    style = ZenTheme.typographyTokens.secondaryReadable,
                    color = textColor,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { onAction(ex.action) },
                    modifier = Modifier.zenMinTouchTarget().testTag("readiness_fix_${ex.id}"),
                ) {
                    Text(
                        text = actionLabel,
                        style = ZenTheme.typographyTokens.instrumentLabel,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        InstrumentAxis()
    }
}

@Composable
private fun ActivePracticeReturnRow(
    activePractice: ActivePracticeType,
    sanctum: ActiveSanctumUi?,
    onReturn: () -> Unit,
) {
    val fallbackTitle =
        stringResource(
            when (activePractice) {
                ActivePracticeType.SEQUENCE -> R.string.home_active_banner_sequence
                ActivePracticeType.LIMINAL -> R.string.home_active_banner_liminal
                ActivePracticeType.NONE -> R.string.home_active_banner_sequence
            },
        )
    InstrumentCard(
        onClick = onReturn,
        borderColor = MaterialTheme.colorScheme.primary,
        modifier = Modifier.zenMinTouchTarget().testTag("active_practice_banner"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = sanctum?.title ?: fallbackTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = sanctum?.subtitle ?: stringResource(R.string.sanctum_return_active),
                    style = ZenTheme.typographyTokens.secondaryReadable,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (sanctum != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = DurationFormatter.formatCountUp(sanctum.elapsedMs),
                    style = ZenTheme.typographyTokens.labelMono,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
 * Fixed bottom Studio / Journal doors (plan 0004 §2.1, §6.1, §6.2).
 *
 * Ordinary 56 dp text buttons that appear only on Sanctum and disappear on nested and active routes.
 */
@Composable
private fun SanctumDoorRow(
    onOpenStudio: () -> Unit,
    onOpenJournal: () -> Unit,
) {
    val spacing = ZenTheme.spacing
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("sanctum_door_row"),
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            InstrumentAxis()
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.pageGutter, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                    Modifier
                        .defaultMinSize(minWidth = 88.dp, minHeight = 56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onOpenStudio)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag("door_studio"),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(R.string.door_studio),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Start,
                    )
                }
                Box(
                    modifier =
                    Modifier
                        .defaultMinSize(minWidth = 88.dp, minHeight = 56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onOpenJournal)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag("door_journal"),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = stringResource(R.string.door_journal),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureEntryRow(
    entry: FeatureEntry,
    onClick: () -> Unit,
) {
    InstrumentCard(
        onClick = onClick,
        modifier = Modifier.zenMinTouchTarget().testTag("feature_card_${entry.id}"),
    ) {
        Text(
            text = stringResource(entry.titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(entry.subtitleRes),
            style = ZenTheme.typographyTokens.secondaryReadable,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
