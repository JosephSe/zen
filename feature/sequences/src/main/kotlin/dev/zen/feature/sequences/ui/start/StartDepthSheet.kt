package dev.zen.feature.sequences.ui.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import dev.zen.core.designsystem.component.ZenModalBottomSheet
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.DepthChange
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
import dev.zen.feature.sequences.domain.SequenceSummary
import dev.zen.feature.sequences.domain.formatClock
import dev.zen.feature.sequences.domain.summary
import dev.zen.feature.sequences.ui.MutedOutputWarning

/** What a sit of one sequence would play at [depth]; precomputed so the sheet stays pure UI. */
@Immutable
data class DepthPreview(
    val depth: SadhanaDepth,
    val summary: SequenceSummary,
    val changes: List<DepthChange>,
)

fun MeditationSequence.depthPreviews(): List<DepthPreview> = SadhanaDepth.entries.map { depth ->
    DepthPreview(depth, SadhanaScaler.scale(this, depth).summary(), SadhanaScaler.changes(this, depth))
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
) {
    ZenModalBottomSheet(onDismissRequest = onDismiss) {
        StartDepthContent(sequenceName = sequenceName, previews = previews, onStart = onStart, mutedOutput = mutedOutput)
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
) {
    var selected by rememberSaveable { mutableStateOf(SadhanaDepth.DAILY) }
    val preview = previews.firstOrNull { it.depth == selected }
    // Start is pinned under a scrolling body, so a long plan or a large font cannot push it off the screen.
    Column(modifier = modifier.fillMaxWidth().testTag("start_depth_sheet")) {
        Column(
            modifier =
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DepthBody(sequenceName = sequenceName, selected = selected, onSelect = { selected = it }, preview = preview)
        }
        // Next to Start, so it is seen just before a silent sit would begin.
        if (mutedOutput != null) MutedOutputWarning(mutedOutput, Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp))
        Button(
            onClick = { onStart(selected) },
            modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp).fillMaxWidth().zenMinTouchTarget().testTag("start_sheet_start"),
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Text(stringResource(R.string.sequences_start), modifier = Modifier.padding(start = 6.dp))
        }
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
    val depths = SadhanaDepth.entries
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        depths.forEachIndexed { index, depth ->
            SegmentedButton(
                selected = selected == depth,
                onClick = { onSelect(depth) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = depths.size),
                modifier = Modifier.zenMinTouchTarget().testTag("depth_${depth.name}"),
            ) {
                Text(stringResource(depth.labelRes()), maxLines = 1)
            }
        }
    }
    if (preview != null) {
        Column(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                preview.summary.label(stringResource(R.string.sequences_open_suffix)),
                style = MaterialTheme.typography.headlineSmall,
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
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
