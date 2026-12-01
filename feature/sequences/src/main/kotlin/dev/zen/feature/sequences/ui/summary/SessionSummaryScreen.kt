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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.DurationFormatter
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionRecord
import dev.zen.feature.sequences.ui.FittedReadout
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
) {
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
                    style = MaterialTheme.typography.headlineMedium,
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
                    style = ZenTheme.typographyTokens.timerHero,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().testTag("summary_meditated"),
                )
                Text(
                    text = stringResource(R.string.summary_meditated_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SummaryStats(record)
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
            ) {
                val repeatId = record?.sequenceId
                if (repeatId != null) {
                    OutlinedButton(
                        onClick = { onRepeat(repeatId, state.depth) },
                        modifier = Modifier.zenMinTouchTarget().testTag("summary_repeat"),
                    ) { Text(stringResource(R.string.summary_repeat)) }
                }
                Button(
                    onClick = onDone,
                    modifier = Modifier.zenMinTouchTarget().testTag("summary_done"),
                ) { Text(stringResource(R.string.summary_done)) }
            }
        }
    }
}

@Composable
private fun SummaryStats(record: SessionRecord) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (record.totalBreathsCounted > 0) {
            StatRow(stringResource(R.string.summary_breaths), record.totalBreathsCounted.toString())
        }
        StatRow(
            stringResource(R.string.summary_stages),
            stringResource(R.string.summary_stages_value, record.stagesCompleted, record.stagesPlanned),
        )
        if (record.stagesSkipped > 0) {
            StatRow(stringResource(R.string.summary_skipped), record.stagesSkipped.toString())
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
    }
}

internal fun outcomeTitle(outcome: SessionOutcome): Int = when (outcome) {
    SessionOutcome.COMPLETED -> R.string.session_complete_title
    SessionOutcome.ENDED_EARLY -> R.string.session_ended_title
    SessionOutcome.INTERRUPTED -> R.string.session_interrupted_title
}
