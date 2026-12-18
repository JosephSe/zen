package dev.zen.feature.sequences.ui.summary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.DurationFormatter
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.ActivePracticeTheme
import dev.zen.core.designsystem.component.PracticeTitle
import dev.zen.core.designsystem.component.practiceDigits
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.TelemetryRow
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.ArrivalObservation
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionRecord
import dev.zen.feature.sequences.ui.FittedReadout
import dev.zen.feature.sequences.ui.start.ArrivalDialog
import dev.zen.feature.sequences.ui.start.describe
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SessionSummaryRouteScreen(
    viewModel: SessionSummaryViewModel,
    onDone: () -> Unit,
    onRepeat: (SequenceId, SadhanaDepth) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val done = {
        viewModel.dismiss()
        onDone()
    }
    BackHandler(onBack = done)
    SessionSummaryScreen(
        state = state,
        onChoose = viewModel::choose,
        onCheckIn = viewModel::checkIn,
        onDone = done,
        onRepeat = { id, depth ->
            viewModel.dismiss()
            onRepeat(id, depth)
        },
    )
}

@Composable
fun SessionSummaryScreen(
    state: SessionSummaryUiState,
    onDone: () -> Unit,
    onRepeat: (SequenceId, SadhanaDepth) -> Unit,
    modifier: Modifier = Modifier,
    onChoose: (Boolean, String?) -> Unit = { _, _ -> },
    onCheckIn: ((ArrivalObservation, Boolean) -> Unit)? = null,
) {
    ActivePracticeTheme {
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier =
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val record = state.record
                if (record != null) {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = stringResource(outcomeTitle(record.outcome)),
                        style = PracticeTitle,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.testTag("summary_title"),
                    )
                    Text(
                        text = record.sequenceName.ifBlank { stringResource(R.string.session_untitled) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    // Shrinks to one line at a large font instead of wrapping h:mm:ss.
                    FittedReadout(
                        text = DurationFormatter.formatTimer(record.meditatedMs.milliseconds),
                        style = ZenTheme.typographyTokens.timerHero.practiceDigits(),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().testTag("summary_meditated"),
                    )
                    Text(
                        text = stringResource(R.string.summary_meditated_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SummaryStats(record)
                    state.before?.let { Text("Before · ${it.describe()}") }
                    state.after?.let { Text("After · ${it.describe()}") }
                    if (state.arrivalError) Text("Could not keep this check-in with the sit.")
                    if (onCheckIn != null) {
                        var open by remember { mutableStateOf(false) }
                        TextButton(onClick = { open = true }) { Text("Check rhythm after sitting") }
                        if (open) {
                            ArrivalDialog(onDismiss = { open = false }, onAfter = { value, keep ->
                                onCheckIn(value, keep)
                                open = false
                            })
                        }
                    }
                    state.pitch?.let { pitch ->
                        var note by rememberSaveable(state.note) { mutableStateOf(state.note) }
                        Text("Strike-free $pitch · Night bridge")
                        if (!state.selected) {
                            Row {
                                listOf("Settled", "Stirred", null).forEach { option ->
                                    TextButton(onClick = { note = option }) {
                                        Text((if (note == option) "✓ " else "") + (option ?: "Leave unmarked"))
                                    }
                                }
                            }
                            if (note == "Stirred") TextButton(onClick = { onChoose(false, note) }) { Text("Leave tonight unarmed · no cues") }
                            TextButton(onClick = { onChoose(true, note) }) { Text("Use this tone tonight") }
                        } else {
                            Text("Saved for 8 hours from the end of this sit. Open Tonight → Review tonight to calibrate and arm.")
                        }
                        TextButton(onClick = { onChoose(false, note) }) { Text("Not tonight") }
                    }
                } else if (!state.loading) {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = stringResource(R.string.summary_unavailable),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val repeatId = record?.sequenceId
                    if (repeatId != null) {
                        TextButton(
                            onClick = { onRepeat(repeatId, state.depth) },
                            modifier = Modifier.weight(1f).testTag("summary_repeat"),
                        ) { Text(stringResource(R.string.summary_repeat)) }
                    }
                    PracticeButton(
                        label = stringResource(R.string.summary_done),
                        onClick = onDone,
                        modifier = Modifier.weight(1f).testTag("summary_done"),
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryStats(record: SessionRecord) {
    InstrumentCard {
        if (record.totalBreathsCounted > 0) {
            TelemetryRow(stringResource(R.string.summary_breaths), record.totalBreathsCounted.toString())
        }
        TelemetryRow(
            stringResource(R.string.summary_stages),
            stringResource(R.string.summary_stages_value, record.stagesCompleted, record.stagesPlanned),
        )
        if (record.stagesSkipped > 0) {
            TelemetryRow(stringResource(R.string.summary_skipped), record.stagesSkipped.toString())
        }
    }
}

internal fun outcomeTitle(outcome: SessionOutcome): Int = when (outcome) {
    SessionOutcome.COMPLETED -> R.string.session_complete_title
    SessionOutcome.ENDED_EARLY -> R.string.session_ended_title
    SessionOutcome.INTERRUPTED -> R.string.session_interrupted_title
}
