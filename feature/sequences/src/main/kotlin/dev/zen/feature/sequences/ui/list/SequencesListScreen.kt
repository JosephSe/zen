package dev.zen.feature.sequences.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.designsystem.component.DeletedRecordSnackbar
import dev.zen.core.designsystem.component.StageStrip
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.ui.MutedOutputWarning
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
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val copySuffix = stringResource(R.string.sequences_copy_suffix)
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
    )
}

@OptIn(ExperimentalMaterial3Api::class)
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
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var renameTarget by remember { mutableStateOf<SequenceCardUi?>(null) }
    var depthTarget by remember { mutableStateOf<SequenceCardUi?>(null) }

    val deleted = uiState.recentlyDeleted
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
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewSequence,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.sequences_new)) },
                modifier = Modifier.testTag("sequences_new_fab"),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        if (!uiState.isLoading && uiState.cards.isEmpty() && !uiState.sitRunning) {
            EmptyState(modifier = Modifier.padding(innerPadding))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = PaddingValues(start = ZenDimens.ScreenPadding, end = ZenDimens.ScreenPadding, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(ZenDimens.CardSpacing),
            ) {
                if (uiState.sitRunning) {
                    item(key = "return_banner") { ReturnToSitBanner(onClick = onReturnToSession) }
                }
                uiState.mutedOutput?.let { muted ->
                    item(key = "muted_output") { MutedOutputWarning(muted, Modifier.testTag("sequences_muted_output")) }
                }
                items(uiState.cards, key = { it.id.value }) { card ->
                    SequenceCard(
                        card = card,
                        onOpen = { onOpenSequence(card.id) },
                        // ▶ is the one-tap bypass: Daily, exactly as saved (plan 0003 §2.1).
                        onStart = { onStartSequence(card.id, SadhanaDepth.DAILY) },
                        onChooseDepth = { depthTarget = card },
                        onDuplicate = { onDuplicate(card.id) },
                        onRename = { renameTarget = card },
                        onDelete = { onDelete(card.id) },
                    )
                }
            }
        }
    }

    depthTarget?.let { target ->
        StartDepthSheet(
            sequenceName = target.name,
            previews = target.depthPreviews,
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
private fun SequenceCard(
    card: SequenceCardUi,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onChooseDepth: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val displayName = card.name.ifBlank { stringResource(R.string.sequences_untitled) }
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().testTag("sequence_card_${card.id.value}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.zenMinTouchTarget()) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_actions, displayName),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.sequences_duplicate)) },
                            onClick = {
                                menuOpen = false
                                onDuplicate()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.sequences_rename)) },
                            onClick = {
                                menuOpen = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.sequences_delete)) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            }
            Text(
                text =
                stringResource(
                    R.string.sequences_summary_line,
                    card.summary.label(stringResource(R.string.sequences_open_suffix)),
                    pluralStringResource(R.plurals.sequences_stage_count, card.summary.stageCount, card.summary.stageCount),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StageStrip(segments = card.segments, modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onChooseDepth,
                    modifier = Modifier.zenMinTouchTarget().testTag("sequence_depth_${card.id.value}"),
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.cd_choose_depth, displayName))
                }
                FilledTonalButton(
                    onClick = onStart,
                    modifier = Modifier.zenMinTouchTarget().testTag("sequence_start_${card.id.value}"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.sequences_start), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(ZenDimens.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.sequences_empty_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.sequences_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("sequences_return_banner"),
        colors =
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Text(stringResource(R.string.sequences_return_to_sit), style = MaterialTheme.typography.titleMedium)
        }
    }
}
