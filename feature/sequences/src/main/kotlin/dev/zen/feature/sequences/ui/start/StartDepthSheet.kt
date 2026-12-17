package dev.zen.feature.sequences.ui.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zen.core.common.AudioOutput
import dev.zen.core.designsystem.component.InstrumentPrimaryButton
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.SegmentedInstrumentBar
import dev.zen.core.designsystem.component.ZenModalBottomSheet
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.DepthChange
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
import dev.zen.feature.sequences.domain.SequenceSummary
import dev.zen.feature.sequences.domain.formatClock
import dev.zen.feature.sequences.domain.summary
import dev.zen.feature.sequences.domain.waveConfig
import dev.zen.feature.sequences.ui.MutedOutputWarning

/** What a sit of one sequence would play at [depth]; precomputed so the sheet stays pure UI. */
@Immutable
data class DepthPreview(
    val depth: SadhanaDepth,
    val summary: SequenceSummary,
    val changes: List<DepthChange>,
    val firstWave: PranicWaveConfig? = null,
)

fun MeditationSequence.depthPreviews(): List<DepthPreview> = SadhanaDepth.entries.map { depth ->
    val scaled = SadhanaScaler.scale(this, depth)
    DepthPreview(depth, scaled.summary(), SadhanaScaler.changes(this, depth), scaled.stages.firstOrNull()?.spec?.waveConfig)
}

/** The Start sheet with the one-thumb `Short · Daily · Deep` dial (plan 0003 §2.1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartDepthSheet(
    sequenceName: String,
    previews: List<DepthPreview>,
    onStart: (SadhanaDepth) -> Unit,
    onDismiss: () -> Unit,
    mutedOutput: AudioOutput? = null,
    onArrival: ((SadhanaDepth, ArrivalPreludePlan) -> Unit)? = null,
) {
    ZenModalBottomSheet(onDismissRequest = onDismiss) {
        StartDepthContent(sequenceName = sequenceName, previews = previews, onStart = onStart, mutedOutput = mutedOutput, onArrival = onArrival)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartDepthContent(
    sequenceName: String,
    previews: List<DepthPreview>,
    onStart: (SadhanaDepth) -> Unit,
    modifier: Modifier = Modifier,
    mutedOutput: AudioOutput? = null,
    onArrival: ((SadhanaDepth, ArrivalPreludePlan) -> Unit)? = null,
) {
    var selected by rememberSaveable { mutableStateOf(SadhanaDepth.DAILY) }
    val preview = previews.firstOrNull { it.depth == selected }
    var open by remember { mutableStateOf(false) }
    var arrival by remember(selected) { mutableStateOf<ArrivalPreludePlan?>(null) }
    if (open) {
        ArrivalDialog(preview?.firstWave, onDismiss = { open = false }, onPlan = {
            arrival = it
            open = false
        })
    }
    // Start is pinned under a scrolling body, so a long plan or a large font cannot push it off the screen.
    Column(modifier = modifier.fillMaxWidth().testTag("start_depth_sheet")) {
        Column(
            modifier =
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 4.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DepthBody(sequenceName = sequenceName, selected = selected, onSelect = { selected = it }, preview = preview)
            if (onArrival != null) {
                OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("arrive_first")) {
                    Text(arrival?.let { "Arrival · 60 s at ${it.wave.cycleMs / 1000.0} s per cycle · Change" } ?: "Arrive first")
                }
            }
        }
        // Next to Start, so it is seen just before a silent sit would begin.
        if (mutedOutput != null) MutedOutputWarning(mutedOutput, Modifier.padding(horizontal = 24.dp).padding(bottom = 10.dp))
        InstrumentPrimaryButton(
            text = stringResource(R.string.sequences_start),
            icon = Icons.Rounded.PlayArrow,
            onClick = {
                val plan = arrival
                if (plan != null && onArrival != null) onArrival(selected, plan) else onStart(selected)
            },
            modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp).fillMaxWidth().testTag("start_sheet_start"),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DepthBody(
    sequenceName: String,
    selected: SadhanaDepth,
    onSelect: (SadhanaDepth) -> Unit,
    preview: DepthPreview?,
) {
    val untitled = stringResource(R.string.sequences_untitled)
    Text(
        stringResource(R.string.start_sheet_title, sequenceName.ifBlank { untitled }),
        style = MaterialTheme.typography.titleLarge,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    SegmentedInstrumentBar(
        options = SadhanaDepth.entries,
        selected = selected,
        onSelect = onSelect,
        label = { stringResource(it.labelRes()) },
        optionModifier = { Modifier.testTag("depth_${it.name}") },
    )
    if (preview != null) {
        RecessedWell(
            contentPadding = PaddingValues(10.dp),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(
                preview.summary.label(stringResource(R.string.sequences_open_suffix)),
                style = ZenTheme.typographyTokens.cadenceMetric,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("depth_total"),
            )
            Text(
                stringResource(selected.hintRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (selected != SadhanaDepth.DAILY && preview.changes.isEmpty()) {
                Text(
                    stringResource(R.string.depth_no_changes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            preview.changes.forEach { change -> ChangeRow(change) }
        }
    }
}

@Composable
private fun ChangeRow(change: DepthChange) {
    val name = change.stageName.ifBlank { stringResource(R.string.editor_stage_placeholder, change.index + 1) }
    val value =
        when (change) {
            is DepthChange.Length -> stringResource(R.string.depth_change_value, formatClock(change.from), formatClock(change.to))
            is DepthChange.Beads -> stringResource(R.string.depth_change_value, change.from.toString(), change.to.toString())
        }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(value, style = ZenTheme.typographyTokens.labelMono, color = MaterialTheme.colorScheme.primary)
    }
}

private fun SadhanaDepth.labelRes(): Int = when (this) {
    SadhanaDepth.SHORT -> R.string.depth_short
    SadhanaDepth.DAILY -> R.string.depth_daily
    SadhanaDepth.DEEP -> R.string.depth_deep
}

private fun SadhanaDepth.hintRes(): Int = when (this) {
    SadhanaDepth.SHORT -> R.string.depth_short_hint
    SadhanaDepth.DAILY -> R.string.depth_daily_hint
    SadhanaDepth.DEEP -> R.string.depth_deep_hint
}
