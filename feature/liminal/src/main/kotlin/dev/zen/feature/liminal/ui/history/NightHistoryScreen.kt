package dev.zen.feature.liminal.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.designsystem.component.DeletableRow
import dev.zen.core.designsystem.component.DeletedRecordSnackbar
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.RecallStatus
import dev.zen.feature.liminal.ui.summary.modeName
import dev.zen.feature.liminal.ui.summary.outcomeTitle
import dev.zen.feature.liminal.ui.summary.tagLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun NightHistoryRouteScreen(
    viewModel: NightHistoryViewModel,
    onBack: () -> Unit,
    onOpenNight: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    NightHistoryScreen(
        state = state,
        onBack = onBack,
        onOpenNight = { id ->
            // The snackbar leaves with the list, so a delete still on offer is final now.
            viewModel.commitDelete()
            onOpenNight(id)
        },
        onDelete = viewModel::delete,
        onUndoDelete = viewModel::undoDelete,
        onCommitDelete = viewModel::commitDelete,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NightHistoryScreen(
    state: NightHistoryUiState,
    onBack: () -> Unit,
    onOpenNight: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (Long) -> Unit = {},
    onUndoDelete: (Long) -> Unit = {},
    onCommitDelete: (Long) -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val formatter = remember(zone) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(zone) }
    val snackbarHostState = remember { SnackbarHostState() }
    val pending = state.pendingDelete
    DeletedRecordSnackbar(
        key = pending?.id,
        name = pending?.let { stringResource(modeName(it.mode)) }.orEmpty(),
        hostState = snackbarHostState,
        onUndo = onUndoDelete,
        onTimeout = onCommitDelete,
    )
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.night_history_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.zenMinTouchTarget()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag("night_history_list"),
            contentPadding = PaddingValues(horizontal = ZenDimens.ScreenPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ZenDimens.CardSpacing),
        ) {
            if (!state.loading && state.nights.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.night_history_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("night_history_empty"),
                    )
                }
            } else if (state.nights.isNotEmpty()) {
                item(key = "totals") {
                    RecessedWell {
                        Text(
                            text =
                            pluralStringResource(R.plurals.night_history_totals, state.nightCount, state.nightCount) +
                                " · " + pluralStringResource(R.plurals.night_bookmarks, state.bookmarkCount, state.bookmarkCount),
                            style = ZenTheme.typographyTokens.labelMono,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.testTag("night_history_totals"),
                        )
                    }
                }
            }
            items(items = state.nights, key = { it.id }) { night ->
                DeletableRow(
                    onDelete = { onDelete(night.id) },
                    onClick = { onOpenNight(night.id) },
                    modifier = Modifier.animateItem(),
                    contentModifier = Modifier.testTag("night_history_row_${night.id}"),
                ) {
                    NightRow(night, formatter.format(Instant.ofEpochMilli(night.startedWall)))
                }
            }
        }
    }
}

@Composable
private fun NightRow(night: NightRecord, startedText: String) {
    InstrumentCard(borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)) {
        Text(text = stringResource(modeName(night.mode)), style = MaterialTheme.typography.titleMedium)
        Text(text = startedText, style = ZenTheme.typographyTokens.labelMono, color = MaterialTheme.colorScheme.outline)
        val details =
            buildList {
                add(stringResource(outcomeTitle(night.outcome)))
                add(pluralStringResource(R.plurals.night_chimes, night.cuesFired, night.cuesFired))
                add(pluralStringResource(R.plurals.night_bookmarks, night.bookmarksCount, night.bookmarksCount))
            }
        Text(
            text = details.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = if (night.outcome == NightOutcome.COMPLETED) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (night.recallStatus == RecallStatus.COMPLETE) {
            val labels = night.bookmarks.mapNotNull { event ->
                PhenomenonTag.entries.find { it.name == event.phenomenonTag }?.label?.let { label ->
                    if (event.editedAtWall != null) "$label (edited)" else label
                }
            }
            if (labels.isNotEmpty()) Text(labels.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        }
        if (night.tags.isNotEmpty()) {
            Text(
                text = night.tags.sortedBy { it.ordinal }.map { stringResource(tagLabel(it)) }.joinToString(", "),
                style = ZenTheme.typographyTokens.labelMono,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}
