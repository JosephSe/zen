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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.designsystem.component.DeletedRecordSnackbar
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeHeader
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.PracticeSection
import dev.zen.core.designsystem.component.PracticeStops
import dev.zen.core.designsystem.component.SequenceScore
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.toScoreItems
import dev.zen.feature.sequences.domain.truthfulSummaryLabel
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
    val inlineDepth = isLargeFontScale() || LocalConfiguration.current.screenHeightDp < 500
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedSequenceId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDepth by rememberSaveable { mutableStateOf(SadhanaDepth.DAILY) }
    var renameTarget by remember { mutableStateOf<SequenceCardUi?>(null) }
    var depthTarget by remember { mutableStateOf<SequenceCardUi?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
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
                PracticeHeader(
                    title = stringResource(R.string.sequences_list_title),
                    backLabel = stringResource(R.string.cd_back),
                    onBack = onBack,
                    actions = {
                        IconButton(
                            onClick = onOpenHistory,
                            modifier = Modifier.zenMinTouchTarget().testTag("sequences_history_button"),
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = stringResource(R.string.cd_open_history))
                        }
                    },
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
                            PracticeButton(
                                label = stringResource(R.string.sequences_return_to_sit),
                                onClick = onReturnToSession,
                                modifier = Modifier.fillMaxWidth().testTag("sequences_bottom_return"),
                            )
                        } else {
                            if (!inlineDepth) DepthStops(selectedDepth, "sadhana_depth") { selectedDepth = it }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PracticeButton(
                                    label = stringResource(R.string.sadhana_begin_cta),
                                    onClick = { onStartSequence(activeCard.id, selectedDepth) },
                                    modifier = Modifier.weight(1f).testTag("sequence_start_${activeCard.id.value}"),
                                )
                                OutlinedButton(
                                    onClick = { depthTarget = activeCard },
                                    modifier = Modifier.size(56.dp).testTag("sequence_depth_${activeCard.id.value}"),
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Icon(Icons.Rounded.Tune, stringResource(R.string.cd_choose_depth, activeCard.name.ifBlank { untitled }))
                                }
                            }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        if (!uiState.isLoading && uiState.cards.isEmpty() && !uiState.sitRunning) {
            EmptyState(onNewSequence, onOpenAcousticProfiles, Modifier.padding(innerPadding))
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
                if (uiState.sitRunning && activeCard == null) {
                    item(key = "return_banner") { ReturnToSitBanner(onClick = onReturnToSession) }
                }

                uiState.mutedOutput?.let { muted ->
                    item(key = "muted_output") { MutedOutputWarning(muted, Modifier.testTag("sequences_muted_output")) }
                }

                if (activeCard != null) {
                    val name = activeCard.name.ifBlank { untitled }
                    item("library") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.studio_practices), Modifier.weight(1f), style = PracticeHeading)
                            TextButton(onNewSequence, Modifier.testTag("sequences_new_fab")) {
                                Icon(Icons.Rounded.Add, null)
                                Text(stringResource(R.string.sadhana_new_short))
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            uiState.cards.forEach { card ->
                                val chosen = card.id == activeCard.id
                                Surface(
                                    modifier = Modifier.clip(CircleShape)
                                        .selectable(chosen, role = Role.Tab) { selectedSequenceId = card.id.value }
                                        .testTag("sequence_card_${card.id.value}"),
                                    color = if (chosen) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                                    contentColor = if (chosen) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onBackground,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Text(card.name.ifBlank { untitled }, Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                                }
                            }
                        }
                    }
                    item("score_header") {
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), style = PracticeHeading)
                            IconButton({ onOpenSequence(activeCard.id) }, Modifier.testTag("studio_edit")) {
                                Icon(Icons.Rounded.Edit, stringResource(R.string.editor_title_edit))
                            }
                            Box {
                                IconButton({ menuOpen = true }) {
                                    Icon(Icons.Rounded.MoreVert, stringResource(R.string.cd_more_actions, name))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem({ Text(stringResource(R.string.sequences_rename)) }, {
                                        menuOpen = false
                                        renameTarget = activeCard
                                    })
                                    DropdownMenuItem({ Text(stringResource(R.string.sequences_duplicate)) }, {
                                        menuOpen = false
                                        onDuplicate(activeCard.id)
                                    })
                                    DropdownMenuItem({ Text(stringResource(R.string.sequences_delete)) }, {
                                        menuOpen = false
                                        onDelete(activeCard.id)
                                    })
                                }
                            }
                        }
                        val practice = activeCard.practice
                        val summary = remember(practice, selectedDepth) {
                            practice?.let { SadhanaScaler.scale(it, selectedDepth).truthfulSummaryLabel() }
                        }
                        if (summary != null) Text(summary.replace(" + ", " · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (inlineDepth && !uiState.sitRunning) {
                        item("depth") { DepthStops(selectedDepth, "sadhana_depth") { selectedDepth = it } }
                    }
                    activeCard.practice?.let { practice ->
                        item("score") {
                            val score = remember(practice, selectedDepth) { practice.toScoreItems(selectedDepth) }
                            SequenceScore(score, onItemClick = { onOpenSequence(activeCard.id) })
                        }
                    }
                    item("tuning") {
                        PracticeSection(stringResource(R.string.studio_sound)) {
                            TuningSwitchRow(
                                stringResource(R.string.sadhana_ladder_bowls_title),
                                stringResource(R.string.sadhana_ladder_bowls_subtitle),
                                activeCard.harmonicProgression,
                            ) { onToggleHarmonicProgression(activeCard.id, it) }
                            if (activeCard.hasAutoCountCapableStage) {
                                TuningSwitchRow(
                                    stringResource(R.string.spec_wave_auto_count),
                                    stringResource(R.string.sadhana_wave_auto_count_short),
                                    activeCard.autoCountFromWaveEnabled,
                                ) { onToggleAutoCountFromWave(activeCard.id, it) }
                            }
                            if (activeCard.hasWaveStage) {
                                TextButton({ onOpenSequence(activeCard.id) }) { Text(stringResource(R.string.sadhana_tune_wave_in_editor)) }
                            }
                            if (onOpenAcousticProfiles != null) {
                                OutlinedButton(onOpenAcousticProfiles, Modifier.fillMaxWidth().testTag("studio_acoustic_profiles")) {
                                    Text(stringResource(R.string.studio_acoustic_profiles_title))
                                }
                            }
                        }
                    }
                    if (ground != null && activeCard.practice != null && !uiState.sitRunning) {
                        item("hands_occupied") {
                            OutlinedButton({ setup = true }, Modifier.fillMaxWidth().testTag("studio_ground")) {
                                Text(stringResource(R.string.studio_ground))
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
private fun EmptyState(
    onNewSequence: () -> Unit,
    onOpenAcousticProfiles: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ZenDimens.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.sequences_empty_title), style = PracticeHeading)
        Text(
            stringResource(R.string.sequences_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PracticeButton(
            label = stringResource(R.string.sequences_new),
            onClick = onNewSequence,
            modifier = Modifier.testTag("sequences_new_fab"),
        )
        if (onOpenAcousticProfiles != null) {
            TextButton(onOpenAcousticProfiles, Modifier.testTag("studio_acoustic_profiles")) {
                Text(stringResource(R.string.studio_acoustic_profiles_title))
            }
        }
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

@Composable
internal fun DepthStops(depth: SadhanaDepth, prefix: String, onChange: (SadhanaDepth) -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PracticeStops(
            labels = listOf(R.string.depth_short, R.string.depth_daily, R.string.depth_deep),
            tags = SadhanaDepth.entries.map { "${prefix}_${it.name}" },
            selected = depth.ordinal,
        ) { onChange(SadhanaDepth.entries[it]) }
    }
}
