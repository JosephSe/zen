package dev.zen.app.ui.sanctum

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.app.R
import dev.zen.core.common.CadenceDrift
import dev.zen.core.common.DurationFormatter
import dev.zen.core.designsystem.component.CadenceSparkline
import dev.zen.core.designsystem.component.PracticeHeader
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.PracticeTitle
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.RecallStatus
import dev.zen.feature.liminal.ui.history.NightHistoryViewModel
import dev.zen.feature.sequences.domain.CadenceTransfer
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionRecord
import dev.zen.feature.sequences.ui.history.HistoryViewModel
import java.text.DateFormat
import java.util.Date

data class JournalData(
    val sits: List<SessionRecord> = emptyList(),
    val nights: List<NightRecord> = emptyList(),
    val loading: Boolean = false,
    val pendingSitDelete: SessionRecord? = null,
    val pendingNightDelete: NightRecord? = null,
    val onDeleteSit: (Long) -> Unit = {},
    val onUndoSit: (Long) -> Unit = {},
    val onCommitSit: (Long) -> Unit = {},
    val onDeleteNight: (Long) -> Unit = {},
    val onUndoNight: (Long) -> Unit = {},
    val onCommitNight: (Long) -> Unit = {},
)

@Composable
fun journalData(): JournalData {
    val sitsModel = hiltViewModel<HistoryViewModel>()
    val nightsModel = hiltViewModel<NightHistoryViewModel>()
    val sits by sitsModel.uiState.collectAsStateWithLifecycle()
    val nights by nightsModel.uiState.collectAsStateWithLifecycle()
    return JournalData(
        sits = sits.records,
        nights = nights.nights,
        loading = sits.loading || nights.loading,
        pendingSitDelete = sits.pendingDelete,
        pendingNightDelete = nights.pendingDelete,
        onDeleteSit = sitsModel::delete,
        onUndoSit = sitsModel::undoDelete,
        onCommitSit = sitsModel::commitDelete,
        onDeleteNight = nightsModel::delete,
        onUndoNight = nightsModel::undoDelete,
        onCommitNight = nightsModel::commitDelete,
    )
}

private enum class Filter(val label: Int) {
    ALL(R.string.journal_all),
    SIT(R.string.sanctum_face_sit),
    NIGHT(R.string.journal_night),
}

private sealed interface Entry {
    val wall: Long
    val key: String
    data class Sit(val record: SessionRecord) : Entry {
        override val wall = record.startedWall
        override val key = "sit_${record.id}"
    }
    data class Night(val record: NightRecord) : Entry {
        override val wall = record.startedWall
        override val key = "night_${record.id}"
    }
}

@Composable
fun JournalRouteScreen(
    data: JournalData,
    onBack: () -> Unit,
    onOpenSitHistory: () -> Unit,
    onOpenNightHistory: () -> Unit,
    onOpenNight: (Long) -> Unit,
    onOpenInsights: () -> Unit,
    onOpenComparison: () -> Unit,
    onOpenSequence: (SequenceId) -> Unit = {},
    pendingSitDelete: SessionRecord? = null,
    pendingNightDelete: NightRecord? = null,
    onDeleteSit: (Long) -> Unit = {},
    onUndoSit: (Long) -> Unit = {},
    onCommitSit: (Long) -> Unit = {},
    onDeleteNight: (Long) -> Unit = {},
    onUndoNight: (Long) -> Unit = {},
    onCommitNight: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var detailId by rememberSaveable { mutableStateOf<Long?>(null) }
    var tools by remember { mutableStateOf(false) }
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val entries = remember(data, filter) {
        buildList<Entry> {
            if (filter != Filter.NIGHT) data.sits.forEach { add(Entry.Sit(it)) }
            if (filter != Filter.SIT) data.nights.forEach { add(Entry.Night(it)) }
        }.sortedByDescending { it.wall }
    }
    val colors = MaterialTheme.colorScheme
    val snackbarHostState = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
    val pending = pendingNightDelete?.let { it.id to it.profileName.ifBlank { "Night" } }
        ?: pendingSitDelete?.let { it.id to it.sequenceName.ifBlank { "Sit" } }
    dev.zen.core.designsystem.component.DeletedRecordSnackbar(
        key = pending?.first,
        name = pending?.second.orEmpty(),
        hostState = snackbarHostState,
        onUndo = { id ->
            if (pendingNightDelete?.id == id) onUndoNight(id) else onUndoSit(id)
        },
        onTimeout = { id ->
            if (pendingNightDelete?.id == id) onCommitNight(id) else onCommitSit(id)
        },
    )
    Scaffold(
        modifier = modifier.fillMaxSize().testTag("journal_screen"),
        containerColor = colors.background,
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbarHostState) },
        topBar = {
            PracticeHeader(
                title = stringResource(R.string.door_journal),
                backLabel = stringResource(R.string.cd_navigate_back),
                onBack = onBack,
                backModifier = Modifier.testTag("journal_back_button"),
            ) {
                if (isLargeFontScale()) {
                    IconButton(onOpenInsights, Modifier.testTag("journal_insights")) {
                        Icon(Icons.Rounded.Insights, stringResource(R.string.journal_insights_title))
                    }
                } else {
                    TextButton(onOpenInsights, Modifier.testTag("journal_insights")) {
                        Text(stringResource(R.string.journal_insights_title))
                    }
                }
                Box {
                    IconButton({ tools = true }, Modifier.testTag("journal_tools")) {
                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.journal_more))
                    }
                    DropdownMenu(tools, onDismissRequest = { tools = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.journal_compare_title)) },
                            onClick = {
                                tools = false
                                onOpenComparison()
                            },
                            modifier = Modifier.testTag("journal_compare"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.journal_sit_history_title)) },
                            onClick = {
                                tools = false
                                onOpenSitHistory()
                            },
                            modifier = Modifier.testTag("journal_sit_history"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.journal_night_history_title)) },
                            onClick = {
                                tools = false
                                onOpenNightHistory()
                            },
                            modifier = Modifier.testTag("journal_night_history"),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 20.dp)) {
            Row(
                Modifier.fillMaxWidth().selectableGroup().padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Filter.entries.forEach { option ->
                    val selected = filter == option
                    Surface(
                        selected = selected,
                        onClick = { filter = option },
                        shape = CircleShape,
                        color = if (selected) colors.onBackground else colors.background,
                        contentColor = if (selected) colors.background else colors.onBackground,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier.weight(1f).testTag("journal_filter_${option.name}"),
                    ) {
                        Text(stringResource(option.label), Modifier.padding(vertical = 12.dp), textAlign = TextAlign.Center)
                    }
                }
            }
            key(filter) {
                LazyColumn(state = rememberLazyListState(), modifier = Modifier.fillMaxWidth()) {
                    if (entries.isEmpty() && !data.loading) {
                        item {
                            val message = when (filter) {
                                Filter.ALL -> R.string.journal_empty
                                Filter.SIT -> R.string.journal_empty_sit
                                Filter.NIGHT -> R.string.journal_empty_night
                            }
                            Text(stringResource(message), color = colors.onSurfaceVariant)
                        }
                    }
                    items(entries, key = { it.key }) { item ->
                        val timestamp = date.format(Date(item.wall))
                        when (item) {
                            is Entry.Sit -> JournalRow(
                                item.record.sequenceName.ifBlank { stringResource(R.string.sanctum_face_sit) },
                                timestamp + " · " + DurationFormatter.formatCountUp(item.record.meditatedMs),
                                "journal_${item.key}",
                                onDelete = { onDeleteSit(item.record.id) },
                            ) { detailId = item.record.id }

                            is Entry.Night -> JournalRow(
                                stringResource(R.string.journal_night),
                                timestamp + " · " + when (item.record.recallStatus) {
                                    RecallStatus.UNKNOWN -> stringResource(R.string.journal_recall)

                                    RecallStatus.LATER -> stringResource(R.string.journal_later)

                                    RecallStatus.COMPLETE -> androidx.compose.ui.res.pluralStringResource(
                                        dev.zen.feature.liminal.R.plurals.night_bookmarks,
                                        item.record.bookmarksCount,
                                        item.record.bookmarksCount,
                                    )
                                },
                                "journal_${item.key}",
                                onDelete = { onDeleteNight(item.record.id) },
                            ) { onOpenNight(item.record.id) }
                        }
                    }
                }
            }
        }
    }
    data.sits.find { it.id == detailId }?.let { sit ->
        AlertDialog(
            onDismissRequest = { detailId = null },
            title = { Text(sit.sequenceName.ifBlank { stringResource(R.string.sanctum_face_sit) }, style = PracticeHeading) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(date.format(Date(sit.startedWall)))
                    Text(DurationFormatter.formatCountUp(sit.meditatedMs), style = PracticeTitle)
                    Text(
                        stringResource(
                            when (sit.outcome) {
                                SessionOutcome.COMPLETED -> R.string.journal_complete
                                SessionOutcome.ENDED_EARLY -> R.string.journal_early
                                SessionOutcome.INTERRUPTED -> R.string.journal_interrupted
                            },
                        ),
                    )
                    Text(stringResource(R.string.journal_stages, sit.stagesCompleted, sit.stagesPlanned, sit.stagesSkipped))
                    Text(stringResource(R.string.journal_breaths, sit.totalBreathsCounted))
                    val gaps = sit.cadenceDeciseconds?.let(CadenceDrift::unpack).orEmpty()
                    val summary = CadenceDrift.summary(gaps)
                    if (summary != null) {
                        CadenceSparkline(gaps, summary)
                        Text(summary, Modifier.testTag("journal_cadence_summary"))
                        val finalMs = CadenceDrift.quartiles(gaps)?.finalMedianMs
                        if (finalMs != null) {
                            TextButton({
                                val id = sit.sequenceId
                                if (id != null) {
                                    CadenceTransfer.offer(id.value, finalMs)
                                    detailId = null
                                    onOpenSequence(id)
                                }
                            }, Modifier.testTag("journal_use_cadence")) { Text("Use final rhythm in WaveSculptor") }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ detailId = null }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}

@Composable
private fun JournalRow(
    title: String,
    subtitle: String,
    tag: String,
    onDelete: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    HorizontalDivider()
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).testTag(tag)
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = PracticeHeading)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        if (onDelete != null) {
            androidx.compose.material3.TextButton(onDelete, Modifier.testTag("${tag}_delete")) { Text("Delete") }
        }
    }
}
