package dev.zen.feature.liminal.ui.summary

import android.media.AudioManager
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.DurationFormatter
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.designsystem.component.DeletedRecordSnackbar
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.InstrumentIconSquare
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.PracticeTitle
import dev.zen.core.designsystem.component.TelemetryRow
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.domain.JournalSurface
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightLogEvent
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.RecallStatus
import dev.zen.feature.liminal.domain.SweetSpot
import dev.zen.feature.liminal.domain.SweetSpots
import dev.zen.feature.liminal.domain.chimeFeedback
import dev.zen.feature.liminal.ui.components.HypnogramChart
import dev.zen.feature.liminal.ui.formatDb
import dev.zen.feature.liminal.ui.formatPercent
import dev.zen.feature.liminal.ui.insights.HealthDenied
import dev.zen.feature.liminal.ui.insights.hitRateText
import dev.zen.feature.liminal.ui.openHealthConnectSettings
import dev.zen.feature.liminal.ui.rememberHealthPermissionRequest
import java.util.Date
import dev.zen.core.common.BuildConfig as Trials
import java.text.DateFormat as JavaDateFormat

@Composable
fun NightSummaryRouteScreen(
    viewModel: NightSummaryViewModel,
    onDone: () -> Unit,
    onCompare: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val done = {
        viewModel.dismiss()
        onDone()
    }
    BackHandler(onBack = done)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshHealth() }
    // A dream memo never plays on after Home or the lock button.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.pauseMemo() }
    val requestHealth = rememberHealthPermissionRequest(viewModel::onHealthPermissionResult)
    NightSummaryScreen(
        state = state,
        onDone = done,
        onAdopt = viewModel::adopt,
        onTagToggled = viewModel::onTagToggled,
        onNoteChange = viewModel::onNoteChange,
        onToggleMemo = viewModel::toggleMemo,
        onSeekMemo = viewModel::seekMemo,
        onDeleteMemo = viewModel::deleteMemo,
        onUndoMemoDelete = viewModel::undoDeleteMemo,
        onMemoDeleteTimeout = viewModel::commitDeleteMemo,
        onSyncWearable = requestHealth,
        onOpenHealthConnect = { openHealthConnectSettings(context) },
        onSaveRecall = viewModel::saveRecall,
        onLater = viewModel::deferRecall,
        onShowEvidence = viewModel::showEvidence,
        onUseDaytimeLight = viewModel::useDaytimeLight,
        onChooseOrigin = viewModel::chooseOrigin,
        onFamiliar = viewModel::familiar,
        onEditBookmark = viewModel::editBookmark,
        onCompare = onCompare,
    )
}

@Composable
fun NightSummaryScreen(
    state: NightSummaryUiState,
    onDone: () -> Unit,
    onAdopt: (SweetSpot) -> Unit,
    onTagToggled: (NightTag) -> Unit,
    onNoteChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onToggleMemo: (String) -> Unit = {},
    onSeekMemo: (String, Long) -> Unit = { _, _ -> },
    onDeleteMemo: (Long) -> Unit = {},
    onUndoMemoDelete: (Long) -> Unit = {},
    onMemoDeleteTimeout: (Long) -> Unit = {},
    onSyncWearable: () -> Unit = {},
    onOpenHealthConnect: () -> Unit = {},
    onSaveRecall: () -> Unit = {},
    onLater: () -> Unit = {},
    onShowEvidence: () -> Unit = {},
    onUseDaytimeLight: () -> Unit = {},
    onChooseOrigin: (String) -> Unit = {},
    onFamiliar: (Boolean?) -> Unit = {},
    onEditBookmark: (String, PhenomenonTag?, String?) -> Unit = { _, _, _ -> },
    onCompare: () -> Unit = {},
) {
    val context = LocalContext.current
    val time = remember(context) { DateFormat.getTimeFormat(context) }
    val date = remember { JavaDateFormat.getDateInstance(JavaDateFormat.MEDIUM) }
    val clock: (Long) -> String = { time.format(Date(it)) }
    val snackbar = remember { SnackbarHostState() }
    DeletedRecordSnackbar(
        key = state.pendingMemoDelete?.eventId,
        name = state.pendingMemoDelete?.let { stringResource(R.string.summary_memo_name, clock(it.atWall)) }.orEmpty(),
        hostState = snackbar,
        onUndo = onUndoMemoDelete,
        onTimeout = onMemoDeleteTimeout,
    )
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier =
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding()
                    .verticalScroll(key(state.surface) { rememberScrollState() })
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val record = state.record
                val evidence: @Composable () -> Unit = {
                    if (record != null) {
                        if (state.trace != null) {
                            NightTracePanel(
                                trace = state.trace,
                                onChooseOrigin = onChooseOrigin,
                                onCompare = onCompare,
                                clock = clock,
                                sleepReadAtWall = state.sleepReadAtWall,
                            )
                        } else {
                            HypnogramChart(record, state.sweetSpots, state.sleepStages.orEmpty(), canvasTestTag = "summary_timeline")
                        }
                    }
                }
                var arrangingRecall by rememberSaveable { mutableStateOf(false) }
                if (record != null && state.surface == JournalSurface.RECALL) {
                    if (Trials.DREAMS && arrangingRecall) {
                        dev.zen.feature.liminal.ui.dream.DreamArranger(record.id, evidence = evidence, onClose = { arrangingRecall = false })
                    } else {
                        FirstLightRecall(
                            note = state.noteInput,
                            hasRecordings = state.memos.isNotEmpty() || record.voiceMemos.isNotEmpty(),
                            onNoteChange = onNoteChange,
                            onSave = onSaveRecall,
                            onLater = onLater,
                            onUseDaytimeLight = onUseDaytimeLight,
                            onShowEvidence = onShowEvidence,
                            onArrange = { arrangingRecall = true },
                        )
                    }
                } else if (record != null) {
                    Text(
                        text = stringResource(outcomeTitle(record.outcome)),
                        style = PracticeTitle,
                        modifier = Modifier.testTag("summary_title"),
                    )
                    Text(
                        text =
                        stringResource(
                            R.string.summary_subtitle,
                            date.format(Date(record.startedWall)),
                            stringResource(modeName(record.mode)),
                            record.profileName,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Journal(record.tags, state.noteInput, onTagToggled, onNoteChange)
                    if (record.recallStatus != RecallStatus.COMPLETE) {
                        PracticeButton(
                            label = stringResource(R.string.recall_commit),
                            onClick = onSaveRecall,
                            modifier = Modifier.fillMaxWidth().testTag("recall_commit"),
                        )
                    }
                    VoiceMemoSection(state, clock, onToggleMemo, onSeekMemo, onDeleteMemo)
                    BookmarkContext(record, clock)
                    HorizontalDivider()
                    Stats(record, clock)
                    Text("Overnight chimes", style = PracticeHeading)
                    Text(record.chimeFeedback(), Modifier.testTag("chime_feedback"))
                    record.contract?.let { contract ->
                        if (!contract.contract.captureOnly) Text("Up to ${contract.planned} planned")
                        val cutoff = java.time.Instant.ofEpochMilli(contract.cutoffWall).atZone(java.time.ZoneId.of(contract.contract.zone))
                        Text("Cutoff · ${cutoff.toLocalTime()} · ${contract.contract.zone}")
                    }
                    record.observation?.let { observation ->
                        Text("Return anchor", style = PracticeHeading)
                        observation.lastInputWall?.let { Text("Last interaction ${clock(it)}") }
                        if (observation.automaticStart) Text("Observation started at bridge end.")
                        if (observation.fallback == "WAITING") Text("Bridge unfinished")
                        val start = observation.evidenceStartWall
                        val end = observation.evidenceEndWall
                        if (start != null && end != null) {
                            Text("Quiet evidence [ ${clock(start)} – ${clock(end)} ] · ${observation.source.lowercase()}")
                            if (observation.quality == "MOTION_WITH_HR") Text("Wrist heart rate settled relative to the awake baseline.")
                        } else {
                            Text("Quiet evidence unknown")
                        }
                        val reference = when (observation.fallback) {
                            "MANUAL" -> "Manual timer"
                            "PRESET_FALLBACK" -> "Preset fallback"
                            "PRESET" -> "Preset bridge"
                            else -> "Quiet interval end"
                        }
                        Text(observation.chosenAnchorWall?.let { "$reference · cues referenced ${clock(it)}" } ?: "No rebound cues scheduled")
                        Text(if (start != null && end != null) "Sleep may have begun before or after this interval." else "Sleep timing is unknown.")
                    }
                    record.bookmarks.forEach { event ->
                        event.eventUuid?.let { uuid ->
                            androidx.compose.runtime.key(uuid) {
                                BookmarkReport(event, clock(event.atWall), onEditBookmark)
                            }
                        }
                    }
                    if (record.carried) {
                        record.bridgeSitStart?.let { Text("Tone carried from ${clock(it)} sit") }
                        Text("Was this familiar?")
                        Row {
                            listOf(true to "Yes", false to "No", null to "Unmarked").forEach { (answer, label) ->
                                androidx.compose.material3.TextButton(onClick = { onFamiliar(answer) }) {
                                    Text(if (record.familiar == answer) "✓ $label" else label)
                                }
                            }
                        }
                    }
                    var arranging by rememberSaveable(record.id) { mutableStateOf(false) }
                    if (Trials.DREAMS) {
                        TextButton({ arranging = !arranging }, Modifier.testTag("summary_arrange")) {
                            Text(if (arranging) "Close fragments" else "Arrange fragments")
                        }
                    }
                    if (Trials.DREAMS && arranging) {
                        dev.zen.feature.liminal.ui.dream.DreamArranger(record.id, evidence = evidence, onClose = { arranging = false })
                    }
                    if (!Trials.DREAMS || !arranging) evidence()
                    WearableSection(state, clock, onSyncWearable, onOpenHealthConnect)
                    SweetSpotSection(state, clock, onAdopt)
                    if (state.trace == null) EventList(record, state.sweetSpots, clock)
                } else if (!state.loading) {
                    Text(
                        text = stringResource(R.string.summary_unavailable),
                        style = PracticeHeading,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (record == null || state.surface != JournalSurface.RECALL) {
                    PracticeButton(
                        label = stringResource(R.string.summary_done),
                        onClick = onDone,
                        modifier = Modifier.fillMaxWidth().testTag("summary_done"),
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).systemBarsPadding())
        }
    }
}

@Composable
private fun Stats(record: NightRecord, clock: (Long) -> String) {
    InstrumentCard {
        TelemetryRow(stringResource(R.string.summary_lights_out), clock(record.lightsOutWall))
        TelemetryRow(stringResource(R.string.summary_ended), clock(record.endedWall))
        if (record.contract != null) TelemetryRow(stringResource(R.string.summary_chimes), record.cuesFired.toString())
        if (record.cuesDeferred > 0) TelemetryRow(stringResource(R.string.summary_deferred), record.cuesDeferred.toString())
        TelemetryRow(stringResource(R.string.summary_bookmarks), record.bookmarksCount.toString(), valueColor = MaterialTheme.colorScheme.primary)
    }
}

/** Opt-in Health Connect sync and the REM Hit Rate (plan 0003 §4.2). */
@Composable
private fun WearableSection(
    state: NightSummaryUiState,
    clock: (Long) -> String,
    onSyncWearable: () -> Unit,
    onOpenHealthConnect: () -> Unit,
) {
    when (state.health) {
        HealthAccess.UNAVAILABLE -> Unit

        HealthAccess.NOT_GRANTED ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onSyncWearable,
                    modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("summary_health_sync"),
                ) {
                    Text(stringResource(R.string.health_sync))
                }
                if (state.healthDenied) HealthDenied(onOpenHealthConnect, "summary_health_settings")
            }

        HealthAccess.GRANTED -> {
            val stages = state.sleepStages ?: return
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("summary_wearable")) {
                Text(stringResource(R.string.summary_wearable_heading), style = PracticeHeading)
                SleepProvenance(
                    trace = state.trace,
                    readAtWall = state.sleepReadAtWall,
                    clock = clock,
                    sourceTag = "summary_sleep_source",
                    readTag = "summary_sleep_read",
                )
                if (stages.isEmpty()) {
                    Text(
                        text = stringResource(R.string.summary_health_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.remHitRate?.let { rate ->
                        Text(
                            text = hitRateText(rate),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("summary_rem_hit_rate"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SweetSpotSection(state: NightSummaryUiState, clock: (Long) -> String, onAdopt: (SweetSpot) -> Unit) {
    val record = state.record ?: return
    if (record.bookmarks.isEmpty()) return
    Text(stringResource(R.string.summary_sweet_spot_heading), style = PracticeHeading)
    if (state.sweetSpots.isEmpty()) {
        Text(
            text = stringResource(R.string.summary_sweet_spot_none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("summary_sweet_spot_none"),
        )
        return
    }
    state.sweetSpots.forEachIndexed { i, spot ->
        val level = spot.cue.levelDb ?: return@forEachIndexed
        Card(
            modifier = Modifier.fillMaxWidth().testTag("summary_sweet_spot_$i"),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.summary_sweet_spot, clock(spot.cue.atWall), formatPercent(level), clock(spot.bookmark.atWall)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                val profile = state.profile
                // A boost stops at −1..+6 dB over the floor: offer and confirm the level that is actually saved.
                val adopted = profile?.let { SweetSpots.adoptedLevel(level, it) }
                val capped = adopted != null && adopted != level
                when {
                    profile == null || adopted == null -> Unit

                    spot.cue.atWall in state.adoptedCues ->
                        Text(
                            text = stringResource(R.string.summary_adopted, profile.name, formatDb(adopted)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("summary_adopted_$i"),
                        )

                    else ->
                        OutlinedButton(onClick = { onAdopt(spot) }, modifier = Modifier.zenMinTouchTarget().testTag("summary_adopt_$i")) {
                            Text(
                                if (capped) {
                                    stringResource(R.string.summary_adopt_capped, formatDb(adopted), formatDb(level))
                                } else {
                                    stringResource(R.string.summary_adopt, formatDb(adopted))
                                },
                            )
                        }
                }
            }
        }
    }
}

@Composable
private fun VoiceMemoSection(
    state: NightSummaryUiState,
    clock: (Long) -> String,
    onToggle: (String) -> Unit,
    onSeek: (String, Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    if (state.memos.isEmpty()) return
    Text(stringResource(R.string.summary_memos_heading), style = PracticeHeading)
    Text(
        text = stringResource(R.string.summary_memos_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = memoRouteLabel(playbackRoute(LocalContext.current)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("summary_memo_route"),
    )
    state.memos.forEach { memo ->
        key(memo.eventId) {
            val playback = state.playback?.takeIf { it.name == memo.name }
            VoiceMemoRow(memo, playback, clock, onToggle, onSeek, onDelete)
        }
    }
}

@Composable
private fun VoiceMemoRow(
    memo: VoiceMemoItem,
    playback: MemoPlayback?,
    clock: (Long) -> String,
    onToggle: (String) -> Unit,
    onSeek: (String, Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val time = clock(memo.atWall)
    val deleteLabel = stringResource(R.string.summary_memo_delete, time)
    // No swipe-to-delete: it would take over the scrubber's horizontal drag.
    InstrumentCard(
        modifier = Modifier.testTag("summary_memo_${memo.eventId}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val playing = playback?.playing == true
            InstrumentIconSquare(
                icon = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(if (playing) R.string.summary_memo_pause else R.string.summary_memo_play, time),
                onClick = { onToggle(memo.name) },
                size = 48.dp,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                borderColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("summary_memo_play_${memo.eventId}"),
            )
            Column(Modifier.weight(1f)) {
                val length = memo.durationMs
                val position = playback?.positionMs ?: 0L
                Text(
                    text =
                    if (length != null) {
                        stringResource(R.string.summary_memo_title, time, DurationFormatter.formatCountUp(position), DurationFormatter.formatCountUp(length))
                    } else {
                        stringResource(R.string.summary_memo_title_plain, time)
                    },
                    style = ZenTheme.typographyTokens.labelMono,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (length != null && length > 0L) {
                    Slider(
                        value = position.coerceIn(0L, length).toFloat(),
                        onValueChange = { onSeek(memo.name, it.toLong()) },
                        valueRange = 0f..length.toFloat(),
                        modifier = Modifier.fillMaxWidth().testTag("summary_memo_scrub_${memo.eventId}"),
                    )
                }
            }
            IconButton(onClick = { onDelete(memo.eventId) }, modifier = Modifier.zenMinTouchTarget().testTag("summary_memo_delete_${memo.eventId}")) {
                Icon(Icons.Rounded.Delete, contentDescription = deleteLabel, tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

/** Historical records store wall timestamps only. Never infer delivery from missing rows. */
internal fun precedingEvents(events: List<NightLogEvent>, mark: NightLogEvent): List<NightLogEvent> = events.filter {
    it.kind != NightEventKind.USER_BOOKMARK && it.atWall in (mark.atWall - 600_000L) until mark.atWall
}.sortedBy { it.atWall }

@Composable
private fun BookmarkContext(record: NightRecord, clock: (Long) -> String) {
    val marks = remember(record.events) { record.events.filter { it.kind == NightEventKind.USER_BOOKMARK } }
    if (marks.isEmpty()) return
    var expanded by rememberSaveable(record.id) { mutableStateOf<Int?>(null) }
    HorizontalDivider()
    Text(stringResource(R.string.recall_before), style = PracticeHeading)
    Text(stringResource(R.string.recall_window), style = MaterialTheme.typography.bodyMedium)
    Column {
        marks.forEachIndexed { index, mark ->
            TextButton(
                onClick = { expanded = if (expanded == index) null else index },
                modifier = Modifier.fillMaxWidth().testTag("mark_context_$index"),
            ) {
                Text(clock(mark.atWall) + " · " + eventLabel(mark), Modifier.weight(1f))
                Text(stringResource(if (expanded == index) R.string.recall_hide else R.string.recall_view))
            }
            if (expanded == index) {
                val previous = remember(record.events, mark) { precedingEvents(record.events, mark) }
                Column(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp).testTag("mark_history_$index"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (previous.isEmpty()) Text(stringResource(R.string.recall_no_events))
                    previous.forEach { Text(clock(it.atWall) + " · " + eventLabel(it)) }
                }
            }
        }
    }
}

@Composable
private fun EventList(record: NightRecord, spots: List<SweetSpot>, clock: (Long) -> String) {
    val events = record.events.filter { it.kind != NightEventKind.CONDITIONING_PULSE }.sortedBy { it.atWall }
    if (events.isEmpty()) return
    val highlighted = spots.map { it.cue }.toSet()
    Text(stringResource(R.string.summary_events_heading), style = PracticeHeading)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        events.forEachIndexed { i, event ->
            Text(
                text = evidenceMark(event) + "  " + clock(event.atWall) + "  " + eventLabel(event),
                style = MaterialTheme.typography.bodyMedium,
                color = if (event in highlighted || event.kind == NightEventKind.USER_BOOKMARK) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("summary_event_$i"),
            )
        }
    }
}

private fun evidenceMark(event: NightLogEvent): String = when {
    event.kind == NightEventKind.USER_BOOKMARK -> if (event.audioMemo != null) "◈" else "◆"
    event.kind == NightEventKind.GHOST_CUE_DEFERRED -> "○"
    event.deliveryStatus == "EMITTED" -> "●"
    event.deliveryStatus == "SKIPPED" -> "○"
    else -> "◌"
}

@Composable
private fun eventLabel(event: NightLogEvent): String {
    val level = event.levelDb
    if (event.deliveryStatus == "LEGACY_ATTEMPT") return "Earlier cue attempt · Delivery unknown"
    if (event.deliveryStatus == "CLAIMED") return stringResource(R.string.recall_unconfirmed)
    if (event.deliveryStatus == "DELIVERY_UNCERTAIN") return "Cue attempted · Delivery uncertain"
    if (event.deliveryStatus == "SKIPPED") return "Cue skipped · ${event.suppressionReason?.lowercase()}"
    return when (event.kind) {
        NightEventKind.OUTPUT_REPORT -> "Return sound · Emitted"

        NightEventKind.GHOST_CUE_FIRED ->
            if (level != null) {
                stringResource(R.string.summary_event_chime, (event.windowIndex ?: 0) + 1, (event.pulseIndex ?: 0) + 1, formatDb(level), formatPercent(level))
            } else {
                stringResource(R.string.summary_event_chime_plain)
            }

        NightEventKind.WBTB_WAKE -> stringResource(R.string.summary_event_wake, (event.pulseIndex ?: 0) + 1)

        NightEventKind.GHOST_CUE_DEFERRED -> stringResource(R.string.summary_event_deferred)

        NightEventKind.CALIBRATION_SKIPPED -> "Tone skipped · calibration changed"

        NightEventKind.USER_BOOKMARK ->
            stringResource(if (event.audioMemo != null) R.string.summary_event_bookmark_memo else R.string.summary_event_bookmark)

        NightEventKind.CONDITIONING_PULSE -> stringResource(R.string.night_phase_conditioning)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Journal(
    tags: Set<NightTag>,
    note: String,
    onTagToggled: (NightTag) -> Unit,
    onNoteChange: (String) -> Unit,
) {
    Text(stringResource(R.string.summary_journal_heading), style = PracticeHeading)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NightTag.entries.forEach { tag ->
            FilterChip(
                selected = tag in tags,
                onClick = { onTagToggled(tag) },
                label = { Text(stringResource(tagLabel(tag))) },
                modifier = Modifier.testTag("summary_tag_${tag.name}"),
            )
        }
    }
    OutlinedTextField(
        value = note,
        onValueChange = onNoteChange,
        label = { Text(stringResource(R.string.summary_note_label)) },
        minLines = 3,
        modifier = Modifier.fillMaxWidth().testTag("summary_note"),
    )
    Spacer(Modifier.height(4.dp))
}

internal fun outcomeTitle(outcome: NightOutcome): Int = when (outcome) {
    NightOutcome.COMPLETED -> R.string.summary_outcome_completed
    NightOutcome.CANCELLED -> R.string.summary_outcome_cancelled
    NightOutcome.INTERRUPTED -> R.string.summary_outcome_interrupted
}

internal fun modeName(mode: LiminalMode): Int = when (mode) {
    LiminalMode.PASSIVE_TLR -> R.string.setup_mode_tlr
    LiminalMode.WBTB_CANWILD -> R.string.setup_mode_wbtb
}

internal fun tagLabel(tag: NightTag): Int = when (tag) {
    NightTag.VIBRATIONS -> R.string.tag_vibrations
    NightTag.OBE_EXIT -> R.string.tag_obe_exit
    NightTag.LUCID_DREAM -> R.string.tag_lucid_dream
    NightTag.HEARD_AWAKE -> R.string.tag_heard_awake
    NightTag.SLEPT_THROUGH -> R.string.tag_slept_through
    NightTag.WOKE_TOO_FULLY -> R.string.tag_woke_too_fully
}

/** Route and media stream shown before a memo is played. */
internal data class MemoRoute(
    val names: List<String>,
    val volumeStep: Int?,
    val volumeMax: Int?,
)

internal fun memoRouteLabel(route: MemoRoute): String {
    val name = route.names.firstOrNull { it.isNotBlank() } ?: "not reported"
    val stream =
        if (route.volumeStep != null && route.volumeMax != null && route.volumeMax > 0) {
            "Media, step ${route.volumeStep} of ${route.volumeMax}"
        } else {
            "Media"
        }
    return "Playback: $name. $stream."
}

private fun playbackRoute(context: android.content.Context): MemoRoute = runCatching {
    val audio = context.getSystemService(AudioManager::class.java) ?: return MemoRoute(emptyList(), null, null)
    val preferred =
        listOf(
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
            android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        )
    val devices = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
    val chosen = preferred.firstNotNullOfOrNull { type -> devices.firstOrNull { it.type == type } } ?: devices.firstOrNull()
    val name = chosen?.productName?.toString()?.takeIf { it.isNotBlank() } ?: chosen?.type?.toString()
    MemoRoute(
        names = listOfNotNull(name),
        volumeStep = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
        volumeMax = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
    )
}.getOrDefault(MemoRoute(emptyList(), null, null))
