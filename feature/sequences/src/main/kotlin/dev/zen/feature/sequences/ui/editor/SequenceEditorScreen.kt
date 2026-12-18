package dev.zen.feature.sequences.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.designsystem.component.BridgeAudition
import dev.zen.core.designsystem.component.InstrumentAxis
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeHeader
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.toSessionPlan
import dev.zen.feature.sequences.domain.truthfulSummaryLabel
import dev.zen.feature.sequences.ui.list.DepthStops
import dev.zen.feature.sequences.ui.start.LocalArrivalStart
import dev.zen.feature.sequences.ui.start.StartDepthSheet
import dev.zen.feature.sequences.ui.start.depthPreviews
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.time.Instant

@Composable
fun SequenceEditorRouteScreen(
    viewModel: SequenceEditorViewModel,
    onBack: () -> Unit,
    onStart: (SequenceId, SadhanaDepth) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // The muted-stream warning says to raise it with the volume keys: while it shows, they do.
    VolumeKeysAdjust(uiState.mutedOutput)
    val arrivalStart = LocalArrivalStart.current
    LaunchedEffect(uiState.pendingStart) {
        val pending = uiState.pendingStart ?: return@LaunchedEffect
        viewModel.onStartHandled()
        if (pending.arrival != null && arrivalStart != null) {
            arrivalStart(pending.sequenceId, pending.depth, pending.arrival)
        } else {
            onStart(pending.sequenceId, pending.depth)
        }
    }
    SequenceEditorScreen(uiState = uiState, actions = viewModel, onBack = onBack)
}

/** Which bell the Bell sheet is editing. */
private sealed interface BellTarget {
    data class StageEnd(val uiKey: String) : BellTarget

    data object Start : BellTarget

    data object Final : BellTarget
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SequenceEditorScreen(
    uiState: SequenceEditorUiState,
    actions: SequenceEditorActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var specSheetKey by rememberSaveable { mutableStateOf<String?>(null) }
    var bellTarget by remember { mutableStateOf<BellTarget?>(null) }
    var startSheetOpen by rememberSaveable { mutableStateOf(false) }
    var previewDepth by rememberSaveable { mutableStateOf(SadhanaDepth.DAILY) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            PracticeHeader(
                title = stringResource(if (uiState.isUnsavedDraft) R.string.editor_title_new else R.string.editor_title_edit),
                backLabel = stringResource(R.string.cd_back),
                onBack = onBack,
                titleStyle = if (isLargeFontScale()) MaterialTheme.typography.titleMedium else PracticeHeading,
                actions = {
                    IconButton(
                        onClick = actions::undo,
                        enabled = uiState.canUndo,
                        modifier = Modifier.zenMinTouchTarget().testTag("editor_undo"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.editor_undo))
                    }
                    val startLabel = stringResource(R.string.sequences_start)
                    // At a large font the word would push the title out of the bar: the icon alone, labelled.
                    val iconOnly = isLargeFontScale() || LocalConfiguration.current.screenWidthDp < 400
                    FilledTonalButton(
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.onBackground,
                            contentColor = MaterialTheme.colorScheme.background,
                        ),
                        onClick = { startSheetOpen = true },
                        enabled = uiState.isEditable,
                        modifier =
                        Modifier
                            .padding(end = 8.dp)
                            .zenMinTouchTarget()
                            .then(if (iconOnly) Modifier.semantics { contentDescription = startLabel } else Modifier)
                            .testTag("editor_start"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        if (!iconOnly) Text(startLabel, modifier = Modifier.padding(start = 6.dp))
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        when {
            uiState.isLoading -> Box(Modifier.fillMaxSize().padding(innerPadding))

            uiState.notFound ->
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.editor_not_found), style = MaterialTheme.typography.bodyLarge)
                }

            else ->
                EditorContent(
                    uiState = uiState,
                    previewDepth = previewDepth,
                    onPreviewDepthChange = { previewDepth = it },
                    actions = actions,
                    onOpenSpec = { specSheetKey = it },
                    onOpenBell = { bellTarget = it },
                    modifier = Modifier.padding(innerPadding),
                )
        }
    }

    val specStage = uiState.stages.firstOrNull { it.uiKey == specSheetKey }
    if (specStage != null) {
        StageSpecSheet(
            sequenceId = uiState.sequenceId.value,
            spec = specStage.stage.spec,
            onKindChange = { actions.setStageKind(specStage.uiKey, it) },
            onSpecChange = { actions.setStageSpec(specStage.uiKey, it) },
            onWaveEnabledChange = { actions.setStageWaveEnabled(specStage.uiKey, it) },
            onWaveChange = { actions.setStageWave(specStage.uiKey, it) },
            // Only an Undo of this stage: the sheet hides whatever else the newest step would change.
            canUndo = uiState.canUndo && uiState.undoStageKey == specStage.uiKey,
            onUndo = actions::undo,
            onAutoCountChange = { actions.setAutoCountFromWave(specStage.uiKey, it) },
            onDismiss = { specSheetKey = null },
            playedStagesAllowed = uiState.playedStagesAllowedFor(specStage.uiKey),
            mutedOutput = uiState.mutedOutput,
            isPreviewPlaying = uiState.isBellPreviewPlaying,
            onPreviewBell = actions::previewBell,
            onStopPreview = actions::stopBellPreview,
            previewDepth = previewDepth,
            wavePreviewElapsedMs = uiState.wavePreviewElapsedMs,
            onPreviewWave = actions::previewWaveCycle,
            onStopWavePreview = actions::stopWavePreview,
        )
    }

    when (val target = bellTarget) {
        null -> Unit

        BellTarget.Start ->
            uiState.startBell?.let { bell ->
                BellSheet(
                    title = stringResource(R.string.editor_start_bell),
                    bell = bell,
                    onBellChange = actions::setStartBell,
                    isPreviewPlaying = uiState.isBellPreviewPlaying,
                    mutedOutput = uiState.mutedOutput,
                    onPreview = actions::previewBell,
                    onStopPreview = actions::stopBellPreview,
                    onDismiss = { bellTarget = null },
                )
            }

        BellTarget.Final ->
            BellSheet(
                title = stringResource(R.string.bell_sheet_final_title),
                bell = uiState.finalBell,
                onBellChange = actions::setFinalBell,
                isPreviewPlaying = uiState.isBellPreviewPlaying,
                mutedOutput = uiState.mutedOutput,
                onPreview = actions::previewBell,
                onStopPreview = actions::stopBellPreview,
                onDismiss = { bellTarget = null },
            )

        is BellTarget.StageEnd -> {
            val index = uiState.stages.indexOfFirst { it.uiKey == target.uiKey }
            if (index >= 0) {
                BellSheet(
                    title =
                    stringResource(if (uiState.isFinalBellStage(index)) R.string.bell_sheet_final_title else R.string.bell_sheet_title),
                    bell = uiState.bellForStage(index),
                    onBellChange = { actions.setStageBell(target.uiKey, it) },
                    isPreviewPlaying = uiState.isBellPreviewPlaying,
                    mutedOutput = uiState.mutedOutput,
                    onPreview = actions::previewBell,
                    onStopPreview = actions::stopBellPreview,
                    onDismiss = { bellTarget = null },
                )
            }
        }
    }

    if (startSheetOpen && uiState.isEditable) {
        val previews = remember(uiState.stages, uiState.harmonicProgression) { uiState.toSequence(PersistedMeta()).depthPreviews() }
        StartDepthSheet(
            sequenceName = uiState.name,
            previews = previews,
            onArrival = if (LocalArrivalStart.current == null) {
                null
            } else {
                { depth, plan ->
                    startSheetOpen = false
                    actions.startWithArrival(depth, plan)
                }
            },
            onStart = { depth ->
                startSheetOpen = false
                actions.start(depth)
            },
            onDismiss = { startSheetOpen = false },
            mutedOutput = uiState.mutedOutput,
        )
    }
}

@Composable
private fun EditorContent(
    uiState: SequenceEditorUiState,
    previewDepth: SadhanaDepth,
    onPreviewDepthChange: (SadhanaDepth) -> Unit,
    actions: SequenceEditorActions,
    onOpenSpec: (String) -> Unit,
    onOpenBell: (BellTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val reorderState =
        rememberReorderableLazyListState(listState) { from, to ->
            val fromKey = from.key as? String ?: return@rememberReorderableLazyListState
            val toKey = to.key as? String ?: return@rememberReorderableLazyListState
            actions.dragStage(fromKey, toKey)
        }
    val moveUpLabel = stringResource(R.string.action_move_up)
    val moveDownLabel = stringResource(R.string.action_move_down)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().testTag("editor_list"),
        contentPadding = PaddingValues(horizontal = ZenDimens.ScreenPadding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header") {
            EditorHeader(
                uiState = uiState,
                previewDepth = previewDepth,
                onNameChange = actions::setName,
            )
        }
        item(key = "stages_header") {
            Text(stringResource(R.string.editor_stages_header), style = PracticeHeading)
        }
        itemsIndexed(uiState.stages, key = { _, item -> item.uiKey }) { index, editorStage ->
            ReorderableItem(reorderState, key = editorStage.uiKey) { isDragging ->
                val placeholder = stringResource(R.string.editor_stage_placeholder, index + 1)
                val stageLabel = editorStage.stage.name.ifBlank { placeholder }
                StageRow(
                    index = index,
                    editorStage = editorStage,
                    undoGeneration = uiState.undoGeneration,
                    placeholder = placeholder,
                    bellLabel = bellChipLabel(uiState.bellForStage(index)),
                    earsSealed = uiState.bellForStage(index).earsSealed,
                    isDragging = isDragging,
                    canDelete = uiState.canDeleteStage,
                    dragHandle = {
                        IconButton(
                            onClick = {},
                            modifier = Modifier.draggableHandle(onDragStopped = { actions.endStageDrag() }).zenMinTouchTarget(),
                        ) {
                            Icon(Icons.Rounded.DragHandle, contentDescription = stringResource(R.string.cd_drag_stage, stageLabel))
                        }
                    },
                    onNameChange = { actions.setStageName(editorStage.uiKey, it) },
                    onOpenSpec = { onOpenSpec(editorStage.uiKey) },
                    onOpenBell = { onOpenBell(BellTarget.StageEnd(editorStage.uiKey)) },
                    onDelete = { actions.removeStage(editorStage.uiKey) },
                    modifier =
                    Modifier.semantics {
                        customActions =
                            buildList {
                                if (index > 0) {
                                    add(
                                        CustomAccessibilityAction(moveUpLabel) {
                                            actions.moveStage(editorStage.uiKey, uiState.stages[index - 1].uiKey)
                                            true
                                        },
                                    )
                                }
                                if (index < uiState.stages.lastIndex) {
                                    add(
                                        CustomAccessibilityAction(moveDownLabel) {
                                            actions.moveStage(editorStage.uiKey, uiState.stages[index + 1].uiKey)
                                            true
                                        },
                                    )
                                }
                            }
                    },
                )
            }
        }
        item(key = "add_stage") {
            OutlinedButton(
                onClick = actions::addStage,
                enabled = uiState.canAddStage,
                modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("editor_add_stage"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Text(stringResource(R.string.editor_add_stage), modifier = Modifier.padding(start = 6.dp))
            }
        }
        item(key = "settings") {
            SequenceSettingsSection(uiState = uiState, actions = actions, onOpenBell = onOpenBell)
        }
        item(key = "preview_depth_bar") {
            EditorDepthPreviewBar(
                selectedDepth = previewDepth,
                onSelectDepth = onPreviewDepthChange,
                onBeginWithDepth = { actions.start(previewDepth) },
                enabled = uiState.isEditable,
            )
        }
    }
}

@Composable
private fun EditorHeader(
    uiState: SequenceEditorUiState,
    previewDepth: SadhanaDepth,
    onNameChange: (String) -> Unit,
) {
    // Local text state: the field never waits on a StateFlow round-trip, so the cursor never jumps.
    // Not saveable: the buffer is the truth, and only Undo changes it behind the field's back.
    var name by remember(uiState.undoGeneration) { mutableStateOf(uiState.name) }
    val savedSequence = remember(uiState.stages, uiState.name, uiState.harmonicProgression) {
        uiState.toSequence(PersistedMeta(createdAt = Instant.EPOCH))
    }
    val scaledPreview = remember(savedSequence, previewDepth) { SadhanaScaler.scale(savedSequence, previewDepth) }
    val depthLabel =
        stringResource(
            when (previewDepth) {
                SadhanaDepth.SHORT -> R.string.depth_short
                SadhanaDepth.DAILY -> R.string.depth_daily
                SadhanaDepth.DEEP -> R.string.depth_deep
            },
        )
    val modeBanner =
        if (previewDepth == SadhanaDepth.DAILY) {
            stringResource(R.string.editor_mode_editing_saved)
        } else {
            stringResource(R.string.editor_mode_previewing, depthLabel)
        }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            shape = RoundedCornerShape(18.dp),
            textStyle = PracticeHeading,
            onValueChange = {
                name = it
                onNameChange(it)
            },
            singleLine = true,
            label = { Text(stringResource(R.string.sequences_name_label)) },
            placeholder = { Text(stringResource(R.string.sequences_untitled)) },
            modifier = Modifier.fillMaxWidth().testTag("editor_name"),
        )
        Text(
            text = scaledPreview.truthfulSummaryLabel().replace(" + ", " · "),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("editor_summary"),
        )
        Text(
            text = modeBanner,
            style = ZenTheme.typographyTokens.instrumentLabel,
            color = if (previewDepth == SadhanaDepth.DAILY) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("editor_mode_banner"),
        )
        InstrumentAxis()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorDepthPreviewBar(
    selectedDepth: SadhanaDepth,
    onSelectDepth: (SadhanaDepth) -> Unit,
    onBeginWithDepth: () -> Unit,
    enabled: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp).testTag("editor_depth_preview_bar"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        InstrumentAxis()
        SectionLabel(stringResource(R.string.editor_preview_depth_label))
        DepthStops(selectedDepth, "editor_preview_depth", onSelectDepth)
        PracticeButton(
            label = stringResource(R.string.editor_begin_with_values),
            onClick = onBeginWithDepth,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("editor_begin_with_preview"),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StageRow(
    index: Int,
    editorStage: EditorStage,
    undoGeneration: Int,
    placeholder: String,
    bellLabel: String,
    earsSealed: Boolean,
    isDragging: Boolean,
    canDelete: Boolean,
    dragHandle: @Composable () -> Unit,
    onNameChange: (String) -> Unit,
    onOpenSpec: () -> Unit,
    onOpenBell: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // As in the header. A saveable value would come back stale after the row scrolled away.
    var name by remember(editorStage.uiKey, undoGeneration) { mutableStateOf(editorStage.stage.name) }
    Card(
        modifier = modifier.fillMaxWidth().testTag("stage_row_$index"),
        colors =
        CardDefaults.cardColors(
            containerColor =
            if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background,
        ),
        border = if (isDragging) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        HorizontalDivider()
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            val large = isLargeFontScale()
            val stageName: @Composable (Modifier) -> Unit = { field ->
                TextField(
                    value = name,
                    textStyle = MaterialTheme.typography.titleMedium,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    onValueChange = {
                        name = it.replace('\n', ' ')
                        onNameChange(name)
                    },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    placeholder = { Text(placeholder) },
                    modifier = field.testTag("stage_name_$index"),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                dragHandle()
                Text(
                    text = String.format("%02d", index + 1),
                    style = ZenTheme.typographyTokens.labelMono,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 8.dp),
                )
                if (large) Spacer(Modifier.weight(1f)) else stageName(Modifier.weight(1f))
                IconButton(
                    onClick = onDelete,
                    enabled = canDelete,
                    modifier = Modifier.zenMinTouchTarget().testTag("stage_delete_$index"),
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_stage, name.ifBlank { placeholder }),
                    )
                }
            }
            if (large) stageName(Modifier.fillMaxWidth())
            FlowRow(
                modifier = Modifier.padding(start = if (large) 0.dp else 52.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                AssistChip(
                    shape = CircleShape,
                    onClick = onOpenSpec,
                    label = { Text(specChipLabel(editorStage.stage.spec)) },
                    modifier = Modifier.testTag("spec_chip_$index"),
                )
                AssistChip(
                    shape = CircleShape,
                    onClick = onOpenBell,
                    label = { Text(bellLabel) },
                    leadingIcon = { Icon(Icons.Rounded.NotificationsNone, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("bell_chip_$index"),
                )
                if (earsSealed) {
                    Icon(
                        Icons.Rounded.SelfImprovement,
                        contentDescription = stringResource(R.string.cd_ears_sealed),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SequenceSettingsSection(
    uiState: SequenceEditorUiState,
    actions: SequenceEditorActions,
    onOpenBell: (BellTarget) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .zenMinTouchTarget()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("editor_settings_toggle"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.editor_settings_header), style = PracticeHeading, modifier = Modifier.weight(1f))
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = stringResource(if (expanded) R.string.cd_collapse else R.string.cd_expand),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionLabel(stringResource(R.string.editor_prep_label))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SequenceRules.PREP_OPTIONS.forEach { option ->
                        FilterChip(
                            selected = uiState.prepDuration == option,
                            onClick = { actions.setPrepDuration(option) },
                            label = {
                                Text(
                                    if (option.inWholeSeconds == 0L) {
                                        stringResource(R.string.editor_prep_off)
                                    } else {
                                        stringResource(R.string.spec_refractory_value, option.inWholeSeconds.toString())
                                    },
                                )
                            },
                            modifier = Modifier.zenMinTouchTarget(),
                        )
                    }
                }
                SwitchRow(
                    title = stringResource(R.string.editor_start_bell),
                    checked = uiState.startBell != null,
                    onCheckedChange = actions::setStartBellEnabled,
                )
                uiState.startBell?.let { bell ->
                    AssistChip(onClick = { onOpenBell(BellTarget.Start) }, label = { Text(bellChipLabel(bell)) })
                }
                SwitchRow(
                    title = stringResource(R.string.editor_harmonic_title),
                    subtitle = stringResource(R.string.editor_harmonic_hint),
                    checked = uiState.harmonicProgression,
                    onCheckedChange = actions::setHarmonicProgression,
                    modifier = Modifier.testTag("editor_harmonic_switch"),
                )
                SectionLabel("Night bridge")
                SwitchRow(
                    title = "Carry closing tone",
                    checked = uiState.bridgeChoice != null,
                    onCheckedChange = { actions.setBridge(if (it) ResonanceCatalog.LAST_OPEN else null) },
                )
                if (uiState.bridgeChoice != null) {
                    AssistChip(onClick = { actions.setBridge(ResonanceCatalog.LAST_OPEN) }, label = { Text("Last Open Horizon entry") })
                    FlowRow {
                        ResonanceCatalog.bowls.forEach { bowl ->
                            AssistChip(
                                shape = CircleShape,
                                onClick = { actions.setBridge(bowl.sourceSoundId) },
                                label = { Text(ResonanceCatalog.pitch(bowl)) },
                            )
                        }
                    }
                    val bowl = if (uiState.stages.isEmpty()) null else uiState.toSequence(PersistedMeta()).toSessionPlan().bridgeBowl()
                    if (bowl == null) {
                        Text("Choose a ladder bowl or use a pitched bowl to enter Open Horizon.")
                    } else {
                        val pitch = ResonanceCatalog.pitch(bowl)
                        Text("Closing practice · $pitch · Night version · strike-free $pitch")
                        BridgeAudition(pitch, { actions.previewBell(Bell(bowl.soundId)) }, actions::stopBellPreview)
                        Text("Calibrate this version in Night Setup before carrying it.")
                    }
                }
                SectionLabel(stringResource(R.string.editor_final_bell))
                AssistChip(
                    shape = CircleShape,
                    onClick = { onOpenBell(BellTarget.Final) },
                    label = { Text(bellChipLabel(uiState.finalBell)) },
                    modifier = Modifier.testTag("final_bell_chip"),
                )
                Text(
                    stringResource(R.string.editor_final_bell_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
