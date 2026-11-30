package dev.zen.feature.sequences.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zen.core.audio.BellCatalog
import dev.zen.core.common.AudioOutput
import dev.zen.core.designsystem.component.DurationPicker
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.formatClock
import java.util.Locale

@Composable
internal fun specChipLabel(spec: StageSpec): String = when (spec) {
    is StageSpec.Timed -> formatClock(spec.duration)
    is StageSpec.Count -> pluralStringResource(R.plurals.spec_count_chip, spec.targetCount, spec.targetCount)
    is StageSpec.OpenHorizon -> stringResource(R.string.spec_open_chip, formatClock(spec.minimumDuration))
}

@Composable
internal fun bellChipLabel(bell: Bell): String = stringResource(R.string.bell_chip, BellCatalog.displayName(bell.soundId), bell.strikes)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StageSpecSheet(
    spec: StageSpec,
    onKindChange: (StageKind) -> Unit,
    onSpecChange: (StageSpec) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val kinds = StageKind.entries
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                kinds.forEachIndexed { index, kind ->
                    SegmentedButton(
                        selected = spec.kind == kind,
                        onClick = { onKindChange(kind) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = kinds.size),
                        modifier = Modifier.testTag("spec_kind_${kind.name}"),
                    ) {
                        Text(
                            stringResource(
                                when (kind) {
                                    StageKind.TIMED -> R.string.spec_kind_timed
                                    StageKind.COUNT -> R.string.spec_kind_count
                                    StageKind.OPEN_HORIZON -> R.string.spec_kind_open
                                },
                            ),
                            maxLines = 1,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            when (spec) {
                is StageSpec.Timed ->
                    DurationPicker(
                        duration = spec.duration,
                        onDurationChange = { onSpecChange(spec.copy(duration = it)) },
                        minDuration = SequenceRules.TIMED_MIN,
                        maxDuration = SequenceRules.TIMED_MAX,
                        quickPresets = SequenceRules.TIMED_PRESETS,
                        modifier = Modifier.testTag("timed_editor"),
                    )

                is StageSpec.Count -> CountSpecEditor(spec = spec, onSpecChange = onSpecChange)

                is StageSpec.OpenHorizon -> OpenHorizonSpecEditor(spec = spec, onSpecChange = onSpecChange)
            }

            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.sheet_done))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CountSpecEditor(
    spec: StageSpec.Count,
    onSpecChange: (StageSpec) -> Unit,
) {
    Column(
        modifier = Modifier.testTag("count_editor"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val targetLabel = stringResource(R.string.spec_count_target)
        SectionLabel(targetLabel)
        Stepper(
            value = spec.targetCount.toString(),
            label = targetLabel,
            canDecrement = spec.targetCount > SequenceRules.COUNT_MIN,
            canIncrement = spec.targetCount < SequenceRules.COUNT_MAX,
            onDecrement = { onSpecChange(spec.withTarget(spec.targetCount - 1)) },
            onIncrement = { onSpecChange(spec.withTarget(spec.targetCount + 1)) },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SequenceRules.COUNT_PRESETS.forEach { preset ->
                FilterChip(
                    selected = spec.targetCount == preset,
                    onClick = { onSpecChange(spec.withTarget(preset)) },
                    label = { Text(preset.toString()) },
                    modifier = Modifier.zenMinTouchTarget(),
                )
            }
        }

        SectionLabel(stringResource(R.string.spec_count_milestone))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SequenceRules.MILESTONE_OPTIONS.filter { it <= spec.targetCount }.forEach { option ->
                FilterChip(
                    selected = spec.milestoneEvery == option,
                    onClick = { onSpecChange(spec.copy(milestoneEvery = option)) },
                    label = {
                        Text(if (option == 0) stringResource(R.string.spec_count_milestone_off) else option.toString())
                    },
                    modifier = Modifier.zenMinTouchTarget(),
                )
            }
        }

        val refractoryLabel = stringResource(R.string.spec_count_refractory)
        SectionLabel(refractoryLabel)
        Stepper(
            value = stringResource(R.string.spec_refractory_value, String.format(Locale.ROOT, "%.1f", spec.minIntervalMs / 1_000.0)),
            label = refractoryLabel,
            canDecrement = spec.minIntervalMs > SequenceRules.MIN_INTERVAL_MS_MIN,
            canIncrement = spec.minIntervalMs < SequenceRules.MIN_INTERVAL_MS_MAX,
            onDecrement = { onSpecChange(spec.copy(minIntervalMs = (spec.minIntervalMs - REFRACTORY_STEP_MS).coerceAtLeast(SequenceRules.MIN_INTERVAL_MS_MIN))) },
            onIncrement = { onSpecChange(spec.copy(minIntervalMs = (spec.minIntervalMs + REFRACTORY_STEP_MS).coerceAtMost(SequenceRules.MIN_INTERVAL_MS_MAX))) },
        )
        Text(
            stringResource(R.string.spec_count_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OpenHorizonSpecEditor(
    spec: StageSpec.OpenHorizon,
    onSpecChange: (StageSpec) -> Unit,
) {
    Column(
        modifier = Modifier.testTag("open_editor"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionLabel(stringResource(R.string.spec_open_minimum))
        DurationPicker(
            duration = spec.minimumDuration,
            onDurationChange = { onSpecChange(spec.copy(minimumDuration = it)) },
            minDuration = SequenceRules.OPEN_MIN,
            maxDuration = SequenceRules.OPEN_MAX,
            quickPresets = SequenceRules.TIMED_PRESETS,
        )
        SwitchRow(
            title = stringResource(R.string.spec_open_whisper),
            subtitle = stringResource(R.string.spec_open_whisper_hint),
            checked = spec.horizonBell != null,
            onCheckedChange = { on ->
                onSpecChange(spec.copy(horizonBell = if (on) Bell(soundId = BellCatalog.BOWL_SOFT) else null))
            },
        )
        spec.horizonBell?.let { bell ->
            SoundChips(selected = bell.soundId, onSelect = { onSpecChange(spec.copy(horizonBell = bell.copy(soundId = it))) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BellSheet(
    title: String,
    bell: Bell,
    isPreviewPlaying: Boolean,
    mutedOutput: AudioOutput?,
    onBellChange: (Bell) -> Unit,
    onPreview: (Bell) -> Unit,
    onStopPreview: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dismiss = {
        onStopPreview()
        onDismiss()
    }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .testTag("bell_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            SectionLabel(stringResource(R.string.bell_sound))
            SoundChips(
                selected = bell.soundId,
                onSelect = { soundId ->
                    onBellChange(bell.copy(soundId = soundId))
                    // Audition the new sound with a single plain strike.
                    onPreview(Bell(soundId = soundId))
                },
            )
            BellPreviewButton(
                isPlaying = isPreviewPlaying,
                onPreview = { onPreview(bell) },
                onStop = onStopPreview,
            )
            if (mutedOutput != null) MutedOutputWarning(mutedOutput)

            SectionLabel(stringResource(R.string.bell_strikes))
            val strikeOptions = (SequenceRules.STRIKES_MIN..SequenceRules.STRIKES_MAX).toList()
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                strikeOptions.forEachIndexed { index, strikes ->
                    SegmentedButton(
                        selected = bell.strikes == strikes,
                        onClick = { onBellChange(bell.copy(strikes = strikes)) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = strikeOptions.size),
                    ) { Text(strikes.toString()) }
                }
            }

            SwitchRow(
                title = stringResource(R.string.bell_vibrate),
                checked = bell.vibrate,
                onCheckedChange = { onBellChange(bell.copy(vibrate = it)) },
            )
            SwitchRow(
                title = stringResource(R.string.bell_ears_sealed),
                subtitle = stringResource(R.string.bell_ears_sealed_hint),
                checked = bell.earsSealed,
                onCheckedChange = { onBellChange(bell.copy(earsSealed = it)) },
                modifier = Modifier.testTag("ears_sealed_switch"),
            )
            TextButton(onClick = dismiss, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.sheet_done))
            }
        }
    }
}

@Composable
private fun BellPreviewButton(
    isPlaying: Boolean,
    onPreview: () -> Unit,
    onStop: () -> Unit,
) {
    OutlinedButton(
        onClick = if (isPlaying) onStop else onPreview,
        modifier = Modifier.zenMinTouchTarget().testTag("bell_preview"),
    ) {
        Icon(if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
        Text(
            stringResource(if (isPlaying) R.string.bell_preview_stop else R.string.bell_preview),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
internal fun MutedOutputWarning(output: AudioOutput) {
    val streamName =
        stringResource(
            when (output) {
                AudioOutput.ALARM -> R.string.bell_output_alarm
                AudioOutput.MEDIA -> R.string.bell_output_media
            },
        )
    Row(
        modifier = Modifier.fillMaxWidth().testTag("muted_output_warning"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(
            stringResource(R.string.bell_output_muted, streamName),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SoundChips(
    selected: String,
    onSelect: (String) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BellCatalog.sounds.forEach { sound ->
            FilterChip(
                selected = sound.id == selected,
                onClick = { onSelect(sound.id) },
                label = { Text(sound.displayName) },
                modifier = Modifier.zenMinTouchTarget(),
            )
        }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().zenMinTouchTarget(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Stepper(
    value: String,
    label: String,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        IconButton(
            onClick = onDecrement,
            enabled = canDecrement,
            modifier = Modifier.zenMinTouchTarget(),
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.cd_decrease, label))
        }
        Text(
            value,
            style = ZenTheme.typographyTokens.timerMedium,
            modifier = Modifier.semantics { contentDescription = "$label $value" },
        )
        IconButton(
            onClick = onIncrement,
            enabled = canIncrement,
            modifier = Modifier.zenMinTouchTarget(),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.cd_increase, label))
        }
    }
}

private fun StageSpec.Count.withTarget(target: Int): StageSpec.Count {
    val clamped = target.coerceIn(SequenceRules.COUNT_MIN, SequenceRules.COUNT_MAX)
    return copy(targetCount = clamped, milestoneEvery = milestoneEvery.coerceAtMost(clamped))
}

private const val REFRACTORY_STEP_MS = 500L
