package dev.zen.feature.sequences.ui.list

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.designsystem.component.DeletedRecordSnackbar
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.InstrumentGhostButton
import dev.zen.core.designsystem.component.InstrumentIconSquare
import dev.zen.core.designsystem.component.InstrumentPrimaryButton
import dev.zen.core.designsystem.component.InstrumentProgressRail
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.SectionEyebrow
import dev.zen.core.designsystem.component.SegmentedInstrumentBar
import dev.zen.core.designsystem.component.StatusBadge
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.ui.MutedOutputWarning
import dev.zen.feature.sequences.ui.start.GroundSetup
import dev.zen.feature.sequences.ui.start.LocalArrivalStart
import dev.zen.feature.sequences.ui.start.LocalGroundAccess
import dev.zen.feature.sequences.ui.start.StartDepthSheet

@Composable
fun SequencesListRouteScreen(
    viewModel: SequencesListViewModel,
    onBack: () -> Unit,
    onOpenSequence: (SequenceId) -> Unit,
    onNewSequence: () -> Unit,
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit,
    onOpenHistory: () -> Unit,
    onReturnToSession: () -> Unit = {},
    onOpenAcousticProfiles: (() -> Unit)? = null,
    embeddedInShell: Boolean = false,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val copySuffix = stringResource(R.string.sequences_copy_suffix)
    val context = LocalContext.current
    // Switching tabs (or opening Settings) leaves this list in the back stack's saved state; a pending Undo
    // is given up then, but not by a rotation, which recreates the screen with the same snackbar owed.
    DisposableEffect(viewModel, context) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) viewModel.onLeave()
        }
    }
    // The muted-stream warning says to raise it with the volume keys: while it shows, they do.
    VolumeKeysAdjust(uiState.mutedOutput)
    SequencesListScreen(
        uiState = uiState,
        onBack = {
            viewModel.onLeave()
            onBack()
        },
        onOpenSequence = {
            viewModel.onLeave()
            onOpenSequence(it)
        },
        onNewSequence = {
            viewModel.onLeave()
            onNewSequence()
        },
        onStartSequence = { id, depth ->
            viewModel.onLeave()
            onStartSequence(id, depth)
        },
        onDuplicate = { viewModel.duplicate(it, copySuffix) },
        onRename = viewModel::rename,
        onDelete = viewModel::delete,
        onUndoDelete = viewModel::undoDelete,
        onUndoDismissed = viewModel::onUndoDismissed,
        onOpenHistory = {
            viewModel.onLeave()
            onOpenHistory()
        },
        onReturnToSession = {
            viewModel.onLeave()
            onReturnToSession()
        },
        onToggleHarmonicProgression = viewModel::toggleHarmonicProgression,
        onToggleAutoCountFromWave = viewModel::toggleAutoCountFromWave,
        onOpenAcousticProfiles = onOpenAcousticProfiles,
        embeddedInShell = embeddedInShell,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SequencesListScreen(
    uiState: SequencesListUiState,
    onBack: () -> Unit,
    onOpenSequence: (SequenceId) -> Unit,
    onNewSequence: () -> Unit,
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit,
    onDuplicate: (SequenceId) -> Unit,
    onRename: (SequenceId, String) -> Unit,
    onDelete: (SequenceId) -> Unit,
    onUndoDelete: (Long) -> Unit,
    onUndoDismissed: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onOpenHistory: () -> Unit = {},
    onReturnToSession: () -> Unit = {},
    onToggleHarmonicProgression: (SequenceId, Boolean) -> Unit = { _, _ -> },
    onToggleAutoCountFromWave: (SequenceId, Boolean) -> Unit = { _, _ -> },
    onOpenAcousticProfiles: (() -> Unit)? = null,
    embeddedInShell: Boolean = false,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedSequenceId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDepth by rememberSaveable { mutableStateOf(SadhanaDepth.DAILY) }
    var renameTarget by remember { mutableStateOf<SequenceCardUi?>(null) }
    var depthTarget by remember { mutableStateOf<SequenceCardUi?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var hands by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(false) }
    val ground = LocalGroundAccess.current

    val activeCard =
        remember(uiState.cards, selectedSequenceId) {
            uiState.cards.firstOrNull { it.id.value == selectedSequenceId } ?: uiState.cards.firstOrNull()
        }

    val deleted = uiState.recentlyDeleted
    if (setup && ground != null && activeCard?.practice != null) GroundSetup(activeCard.practice, selectedDepth, ground) { setup = false }
    val untitled = stringResource(R.string.sequences_untitled)
    DeletedRecordSnackbar(
        key = deleted?.id,
        name = deleted?.name?.ifBlank { untitled }.orEmpty(),
        hostState = snackbarHostState,
        onUndo = onUndoDelete,
        onTimeout = onUndoDismissed,
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (!embeddedInShell) {
                TopAppBar(
                    title = { Text(stringResource(R.string.sequences_list_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.zenMinTouchTarget()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onOpenHistory,
                            modifier = Modifier.zenMinTouchTarget().testTag("sequences_history_button"),
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = stringResource(R.string.cd_open_history))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (activeCard != null && (uiState.cards.isNotEmpty() || uiState.sitRunning)) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    tonalElevation = 0.dp,
                ) {
                    Column(
                        modifier =
                        Modifier
                            .then(if (!embeddedInShell) Modifier.navigationBarsPadding() else Modifier)
                            .fillMaxWidth()
                            .padding(horizontal = ZenDimens.ScreenPadding, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (uiState.sitRunning) {
                            InstrumentPrimaryButton(
                                text = stringResource(R.string.sequences_return_to_sit),
                                icon = Icons.Rounded.SelfImprovement,
                                onClick = onReturnToSession,
                                modifier = Modifier.fillMaxWidth().testTag("sequences_bottom_return"),
                            )
                        } else {
                            InstrumentPrimaryButton(
                                text = stringResource(R.string.sadhana_begin_cta),
                                icon = Icons.Rounded.SelfImprovement,
                                onClick = { onStartSequence(activeCard.id, selectedDepth) },
                                modifier = Modifier.fillMaxWidth().testTag("sequence_start_${activeCard.id.value}"),
                            )
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        if (!uiState.isLoading && uiState.cards.isEmpty() && !uiState.sitRunning) {
            EmptyState(onNewSequence = onNewSequence, modifier = Modifier.padding(innerPadding))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding =
                PaddingValues(
                    start = ZenDimens.ScreenPadding,
                    end = ZenDimens.ScreenPadding,
                    top = 12.dp,
                    bottom = 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Status header
                item(key = "protocol_eyebrow") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionEyebrow(
                            label = stringResource(R.string.sadhana_protocol_engine),
                            trailing = stringResource(R.string.sadhana_resonance_590nm),
                            dotColor = MaterialTheme.colorScheme.primary,
                            labelColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        if (activeCard != null) {
                            val activeName = activeCard.name.ifBlank { untitled }
                            Spacer(Modifier.width(8.dp))
                            InstrumentIconSquare(
                                icon = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.cd_choose_depth, activeName),
                                onClick = { depthTarget = activeCard },
                                size = 36.dp,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.testTag("sequence_depth_${activeCard.id.value}"),
                            )
                        }
                    }
                }

                if (uiState.sitRunning) {
                    item(key = "return_banner") { ReturnToSitBanner(onClick = onReturnToSession) }
                }

                uiState.mutedOutput?.let { muted ->
                    item(key = "muted_output") { MutedOutputWarning(muted, Modifier.testTag("sequences_muted_output")) }
                }

                // Sequence Matrix Selector
                if (activeCard != null) {
                    val activeName = activeCard.name.ifBlank { untitled }
                    item(key = "sequence_matrix") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.sadhana_sequence_matrix),
                                    style = ZenTheme.typographyTokens.labelStatus,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CompactMatrixAction(
                                        icon = Icons.Rounded.ContentCopy,
                                        label = stringResource(R.string.sequences_duplicate).uppercase(),
                                        onClick = { onDuplicate(activeCard.id) },
                                    )
                                    CompactMatrixAction(
                                        icon = Icons.Rounded.Add,
                                        label = stringResource(R.string.sadhana_new_short),
                                        onClick = onNewSequence,
                                        modifier = Modifier.testTag("sequences_new_fab"),
                                    )
                                    Box {
                                        InstrumentIconSquare(
                                            icon = Icons.Rounded.MoreVert,
                                            contentDescription = stringResource(R.string.cd_more_actions, activeName),
                                            onClick = { menuOpen = true },
                                            size = 34.dp,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        )
                                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.editor_title_edit)) },
                                                onClick = {
                                                    menuOpen = false
                                                    onOpenSequence(activeCard.id)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.sequences_rename)) },
                                                onClick = {
                                                    menuOpen = false
                                                    renameTarget = activeCard
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.sequences_delete)) },
                                                onClick = {
                                                    menuOpen = false
                                                    onDelete(activeCard.id)
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            LazyRow(
                                modifier = Modifier.selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(uiState.cards, key = { it.id.value }) { card ->
                                    val isSelected = card.id == activeCard.id
                                    val label = card.name.ifBlank { untitled }
                                    SequenceChip(
                                        name = label,
                                        selected = isSelected,
                                        onClick = { selectedSequenceId = card.id.value },
                                        modifier = Modifier.testTag("sequence_card_${card.id.value}"),
                                    )
                                }
                            }
                        }
                    }

                    // Depth Multiplier Card ("Transmission Scale")
                    item(key = "depth_multiplier") {
                        DepthMultiplierCard(
                            card = activeCard,
                            selectedDepth = selectedDepth,
                            onSelectDepth = { selectedDepth = it },
                        )
                    }

                    if (ground != null && activeCard.practice != null && !uiState.sitRunning) {
                        item(key = "hands_occupied") {
                            Column {
                                androidx.compose.material3.TextButton(onClick = { hands = !hands }) { Text("Hands occupied") }
                                if (hands) androidx.compose.material3.OutlinedButton(onClick = { setup = true }) { Text("Ground Key") }
                            }
                        }
                    }

                    // Ascending Arc Stages Header
                    val stages = activeCard.stagesByDepth[selectedDepth].orEmpty()
                    item(key = "stages_header") {
                        SectionEyebrow(
                            label =
                            stringResource(
                                R.string.sadhana_ascending_arc,
                                pluralStringResource(R.plurals.sequences_stage_count, stages.size, stages.size).uppercase(),
                            ),
                            trailing = stringResource(R.string.sadhana_tap_to_edit),
                        )
                    }

                    // Stage Cards
                    items(stages, key = { "${activeCard.id.value}-${selectedDepth.name}-${it.index}" }) { stage ->
                        StageInstrumentCard(
                            stage = stage,
                            onClick = { onOpenSequence(activeCard.id) },
                        )
                    }

                    // Acoustic & Pacer Tuning Card
                    item(key = "acoustic_tuning") {
                        AcousticAndPacerCard(
                            card = activeCard,
                            onToggleHarmonic = { onToggleHarmonicProgression(activeCard.id, it) },
                            onToggleAutoCount = { onToggleAutoCountFromWave(activeCard.id, it) },
                            onEditSequence = { onOpenSequence(activeCard.id) },
                        )
                    }

                    if (onOpenAcousticProfiles != null) {
                        item(key = "studio_acoustic_profiles") {
                            InstrumentCard(
                                onClick = onOpenAcousticProfiles,
                                modifier = Modifier.zenMinTouchTarget().testTag("studio_acoustic_profiles"),
                            ) {
                                Text(
                                    text = stringResource(R.string.studio_acoustic_profiles_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.studio_acoustic_profiles_subtitle),
                                    style = ZenTheme.typographyTokens.secondaryReadable,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Footer links
                    item(key = "sadhana_footer_links") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = { onOpenSequence(activeCard.id) },
                                modifier = Modifier.zenMinTouchTarget(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.sadhana_edit_full),
                                    style = ZenTheme.typographyTokens.labelMono,
                                )
                            }
                            Text(
                                text = "·",
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            TextButton(
                                onClick = onOpenHistory,
                                modifier = Modifier.zenMinTouchTarget(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.history_title),
                                    style = ZenTheme.typographyTokens.labelMono,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val arrivalStart = LocalArrivalStart.current
    depthTarget?.let { target ->
        StartDepthSheet(
            sequenceName = target.name,
            previews = target.depthPreviews,
            onArrival = arrivalStart?.let { start ->
                { depth, plan ->
                    depthTarget = null
                    start(target.id, depth, plan)
                }
            },
            onStart = { depth ->
                depthTarget = null
                onStartSequence(target.id, depth)
            },
            onDismiss = { depthTarget = null },
            mutedOutput = uiState.mutedOutput,
        )
    }

    renameTarget?.let { target ->
        RenameDialog(
            initialName = target.name,
            onConfirm = { newName ->
                onRename(target.id, newName)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }
}

@Composable
private fun CompactMatrixAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.zenMinTouchTarget(),
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, ZenTheme.colors.cardBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = ZenTheme.typographyTokens.labelMono,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SequenceChip(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        modifier = modifier.zenMinTouchTarget().clip(shape).selectable(selected = selected, role = Role.Tab, onClick = onClick),
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
        border =
        BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else ZenTheme.colors.cardBorder,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected) {
                Box(
                    modifier =
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DepthMultiplierCard(
    card: SequenceCardUi,
    selectedDepth: SadhanaDepth,
    onSelectDepth: (SadhanaDepth) -> Unit,
) {
    val activePreview = card.depthPreviews.firstOrNull { it.depth == selectedDepth }
    val openSuffix = stringResource(R.string.sequences_open_suffix)
    val durationLabel = activePreview?.summary?.label(openSuffix) ?: card.summary.label(openSuffix)
    val breaths = card.totalBreathsByDepth[selectedDepth] ?: 0
    val scaleBadge =
        when (selectedDepth) {
            SadhanaDepth.SHORT -> stringResource(R.string.sadhana_scale_short_badge)
            SadhanaDepth.DAILY -> stringResource(R.string.sadhana_scale_daily_badge)
            SadhanaDepth.DEEP -> stringResource(R.string.sadhana_scale_deep_badge)
        }

    InstrumentCard(modifier = Modifier.testTag("sadhana_depth_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.sadhana_depth_multiplier),
                    style = ZenTheme.typographyTokens.labelStatus,
                    color = MaterialTheme.colorScheme.outline,
                )
                Text(
                    text = stringResource(R.string.sadhana_transmission_scale),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            StatusBadge(
                text = scaleBadge,
                contentColor = MaterialTheme.colorScheme.primary,
            )
        }

        SegmentedInstrumentBar(
            options = SadhanaDepth.entries,
            selected = selectedDepth,
            onSelect = onSelectDepth,
            label = { depth ->
                when (depth) {
                    SadhanaDepth.SHORT -> stringResource(R.string.depth_short)
                    SadhanaDepth.DAILY -> stringResource(R.string.depth_daily)
                    SadhanaDepth.DEEP -> stringResource(R.string.depth_deep)
                }
            },
            subtitle = { depth ->
                when (depth) {
                    SadhanaDepth.SHORT -> "0.65× · 12b+"
                    SadhanaDepth.DAILY -> "1.0× · Core"
                    SadhanaDepth.DEEP -> "1.5× · 2×b"
                }
            },
            optionModifier = { Modifier.testTag("sadhana_depth_${it.name}") },
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.sadhana_estimated_label, durationLabel),
                    style = ZenTheme.typographyTokens.labelMono,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (breaths > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Air,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.sadhana_breath_cadence, breaths),
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun StageInstrumentCard(
    stage: StagePreviewUi,
    onClick: () -> Unit,
) {
    val isOpen = stage.kind == StageKind.OPEN_HORIZON
    val accent = if (isOpen) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    val stageIcon =
        when (stage.kind) {
            StageKind.OPEN_HORIZON -> Icons.Rounded.AllInclusive
            StageKind.COUNT -> if (stage.hasWave) Icons.Rounded.Waves else Icons.Rounded.NotificationsActive
            StageKind.ROUNDS -> Icons.Rounded.Repeat
            StageKind.TIMED -> if (stage.hasWave) Icons.Rounded.Waves else Icons.Rounded.Vibration
        }

    InstrumentCard(
        onClick = onClick,
        borderColor = if (isOpen) MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f) else ZenTheme.colors.cardBorder,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = String.format("%02d", stage.index + 1),
                style = ZenTheme.typographyTokens.labelMono,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 3.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stage.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stage.detailLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusBadge(
                text = stage.frequencyBadge,
                contentColor = accent,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            Icon(
                imageVector = stageIcon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp).padding(top = 2.dp),
            )
        }

        InstrumentProgressRail(
            progress = stage.weightFraction,
            color = accent,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stage.subNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stage.roleTag,
                style = ZenTheme.typographyTokens.labelMono,
                color = accent,
            )
        }
    }
}

@Composable
private fun AcousticAndPacerCard(
    card: SequenceCardUi,
    onToggleHarmonic: (Boolean) -> Unit,
    onToggleAutoCount: (Boolean) -> Unit,
    onEditSequence: () -> Unit,
) {
    InstrumentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.sadhana_acoustic_tuning_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.sadhana_cc0_harmonics),
                style = ZenTheme.typographyTokens.labelMono,
                color = MaterialTheme.colorScheme.outline,
            )
        }

        TuningSwitchRow(
            title = stringResource(R.string.sadhana_ladder_bowls_title),
            subtitle = stringResource(R.string.sadhana_ladder_bowls_subtitle),
            checked = card.harmonicProgression,
            onCheckedChange = onToggleHarmonic,
        )

        if (card.hasAutoCountCapableStage) {
            TuningSwitchRow(
                title = stringResource(R.string.spec_wave_auto_count),
                subtitle = stringResource(R.string.sadhana_wave_auto_count_short),
                checked = card.autoCountFromWaveEnabled,
                onCheckedChange = onToggleAutoCount,
            )
        }

        card.waveSample?.let { wave ->
            RecessedWell(contentPadding = PaddingValues(12.dp)) {
                SectionEyebrow(
                    label = stringResource(R.string.sadhana_pranic_wave_pacer),
                    trailing = stringResource(R.string.sadhana_glide_spec),
                    trailingColor = MaterialTheme.colorScheme.primary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WaveMetricBox(
                        label = stringResource(R.string.sadhana_inhale_crown),
                        value = "${String.format("%02d", wave.inhaleMs / 1000)}s · ${String.format("%02d", wave.crownHoldMs / 1000)}s",
                        modifier = Modifier.weight(1f),
                    )
                    WaveMetricBox(
                        label = stringResource(R.string.sadhana_exhale_base),
                        value = "${String.format("%02d", wave.exhaleMs / 1000)}s · ${String.format("%02d", wave.rootHoldMs / 1000)}s",
                        modifier = Modifier.weight(1f),
                    )
                }
                InstrumentGhostButton(
                    text = stringResource(R.string.sadhana_tune_wave_in_editor),
                    icon = Icons.Rounded.Tune,
                    onClick = onEditSequence,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun TuningSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun WaveMetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, ZenTheme.colors.cardBorder),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = label,
                style = ZenTheme.typographyTokens.labelStatus,
                color = MaterialTheme.colorScheme.outline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = ZenTheme.typographyTokens.timerCompact,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun EmptyState(
    onNewSequence: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(ZenDimens.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.sequences_empty_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.sequences_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InstrumentPrimaryButton(
            text = stringResource(R.string.sequences_new),
            icon = Icons.Rounded.Add,
            onClick = onNewSequence,
            modifier = Modifier.testTag("sequences_new_fab"),
        )
    }
}

@Composable
private fun RenameDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sequences_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.sequences_name_label)) },
                modifier = Modifier.testTag("rename_field"),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.sequences_rename_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.sequences_cancel)) }
        },
    )
}

/** The sit started from here is still running: one tap goes back to it (a second sit would be refused). */
@Composable
private fun ReturnToSitBanner(onClick: () -> Unit) {
    InstrumentCard(
        onClick = onClick,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.zenMinTouchTarget().testTag("sequences_return_banner"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = stringResource(R.string.sequences_return_to_sit),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}
