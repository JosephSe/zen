package dev.zen.feature.sequences.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.DurationFormatter
import dev.zen.core.designsystem.component.DeletableRow
import dev.zen.core.designsystem.component.DeletedRecordSnackbar
import dev.zen.core.designsystem.component.PracticeHeader
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.SessionRecord
import dev.zen.feature.sequences.ui.summary.outcomeTitle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun HistoryRouteScreen(
    viewModel: HistoryViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HistoryScreen(
        state = state,
        onBack = onBack,
        onDelete = viewModel::delete,
        onUndoDelete = viewModel::undoDelete,
        onCommitDelete = viewModel::commitDelete,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (Long) -> Unit = {},
    onUndoDelete: (Long) -> Unit = {},
    onCommitDelete: (Long) -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val formatter = remember(zone) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(zone) }
    val snackbarHostState = remember { SnackbarHostState() }
    val untitled = stringResource(R.string.session_untitled)
    DeletedRecordSnackbar(
        key = state.pendingDelete?.id,
        name = state.pendingDelete?.sequenceName?.ifBlank { untitled }.orEmpty(),
        hostState = snackbarHostState,
        onUndo = onUndoDelete,
        onTimeout = onCommitDelete,
    )
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            PracticeHeader(
                title = stringResource(R.string.history_title),
                backLabel = stringResource(R.string.cd_back),
                onBack = onBack,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag("history_list"),
            contentPadding = PaddingValues(horizontal = ZenDimens.ScreenPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ZenDimens.CardSpacing),
        ) {
            if (!state.loading && state.records.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.history_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("history_empty"),
                    )
                }
            }
            if (state.records.isNotEmpty()) {
                item(key = "totals") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text =
                            pluralStringResource(
                                R.plurals.history_totals,
                                state.sitCount,
                                state.sitCount,
                                DurationFormatter.formatCompactMinutes(state.totalMeditatedMs.milliseconds),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("history_totals"),
                        )
                    }
                }
            }
            items(items = state.records, key = { it.id }) { record ->
                DeletableRow(
                    onDelete = { onDelete(record.id) },
                    modifier = Modifier.animateItem(),
                    contentModifier = Modifier.testTag("history_row_${record.id}"),
                ) {
                    HistoryRow(record = record, startedText = formatter.format(Instant.ofEpochMilli(record.startedWall)))
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(record: SessionRecord, startedText: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 10.dp))
        val duration = DurationFormatter.formatTimer(record.meditatedMs.milliseconds)
        val title = record.sequenceName.ifBlank { stringResource(R.string.session_untitled) }
        if (isLargeFontScale()) {
            Text(title, style = PracticeHeading)
            Text(duration, style = MaterialTheme.typography.titleMedium)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, Modifier.weight(1f), style = PracticeHeading)
                Text(duration, style = MaterialTheme.typography.titleMedium)
            }
        }
        Text(startedText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val details = buildList {
            add(stringResource(outcomeTitle(record.outcome)))
            if (record.totalBreathsCounted > 0) {
                add(pluralStringResource(R.plurals.history_breaths, record.totalBreathsCounted, record.totalBreathsCounted))
            }
        }
        Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
    }
}
