package dev.zen.feature.sequences.ui.editor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.zen.core.audio.BellCatalog
import dev.zen.core.common.AudioOutput
import dev.zen.core.designsystem.component.DurationPicker
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.SingleChoiceRow
import dev.zen.core.designsystem.component.WaveSculptorCanvas
import dev.zen.core.designsystem.component.WaveSculptorMath
import dev.zen.core.designsystem.component.ZenModalBottomSheet
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.PranicWaveRules
import dev.zen.feature.sequences.domain.RoundStep
import dev.zen.feature.sequences.domain.RoundsRules
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.WaveModality
import dev.zen.feature.sequences.domain.WavePreset
import dev.zen.feature.sequences.domain.formatClock
import dev.zen.feature.sequences.domain.playedStages
import dev.zen.feature.sequences.domain.toTiming
import dev.zen.feature.sequences.domain.waveConfig
import dev.zen.feature.sequences.ui.MutedOutputWarning
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import dev.zen.core.common.BuildConfig as Trials

@Composable
internal fun specChipLabel(spec: StageSpec): String {
    val base =
        when (spec) {
            is StageSpec.Timed -> formatClock(spec.duration)
            is StageSpec.Count -> pluralStringResource(R.plurals.spec_count_chip, spec.targetCount, spec.targetCount)
            is StageSpec.OpenHorizon -> stringResource(R.string.spec_open_chip, formatClock(spec.minimumDuration))
            is StageSpec.Rounds -> stringResource(R.string.spec_rounds_chip, spec.rounds, formatClock(spec.totalDuration))
        }
    return if (spec.waveConfig != null) stringResource(R.string.spec_wave_chip, base) else base
}

@Composable
internal fun bellChipLabel(bell: Bell): String = stringResource(R.string.bell_chip, BellCatalog.displayName(bell.soundId), bell.strikes)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StageSpecSheet(
    sequenceId: Long = 0L,
    spec: StageSpec,
    onKindChange: (StageKind) -> Unit,
    onSpecChange: (StageSpec) -> Unit,
    onWaveEnabledChange: (Boolean) -> Unit,
    onWaveChange: (PranicWaveConfig) -> Unit,
    onAutoCountChange: (Boolean) -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    playedStagesAllowed: Int = SequenceRules.PLAYED_STAGES_MAX,
    mutedOutput: AudioOutput? = null,
    isPreviewPlaying: Boolean = false,
    onPreviewBell: (Bell) -> Unit = {},
    onStopPreview: () -> Unit = {},
    previewDepth: SadhanaDepth = SadhanaDepth.DAILY,
    wavePreviewElapsedMs: Long? = null,
    onPreviewWave: (PranicWaveConfig) -> Unit = {},
    onStopWavePreview: () -> Unit = {},
) {
    // A step-bell or wave preview stops with the sheet and on backgrounding (plan 0004 §6.3).
    val currentStopPreview by rememberUpdatedState(onStopPreview)
    val currentStopWave by rememberUpdatedState(onStopWavePreview)
    DisposableEffect(Unit) {
        onDispose {
            currentStopPreview()
            currentStopWave()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        currentStopPreview()
        currentStopWave()
    }
    val depthLabel =
        stringResource(
            when (previewDepth) {
                SadhanaDepth.SHORT -> R.string.depth_short
                SadhanaDepth.DAILY -> R.string.depth_daily
                SadhanaDepth.DEEP -> R.string.depth_deep
            },
        )
    ZenModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text =
                if (previewDepth == SadhanaDepth.DAILY) {
                    stringResource(R.string.editor_mode_editing_saved)
                } else {
                    stringResource(R.string.editor_mode_previewing, depthLabel)
                },
                style = ZenTheme.typographyTokens.instrumentLabel,
                color = if (previewDepth == SadhanaDepth.DAILY) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("stage_sheet_mode_banner"),
            )
            StageKindPicker(
                selected = spec.kind,
                onKindChange = onKindChange,
                canChooseRounds = spec is StageSpec.Rounds || playedStagesAllowed >= RoundsRules.DEFAULT_ROUNDS,
            )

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

                is StageSpec.Rounds ->
                    RoundsSpecEditor(
                        spec = spec,
                        onSpecChange = onSpecChange,
                        playedStagesAllowed = playedStagesAllowed,
                        mutedOutput = mutedOutput,
                        isPreviewPlaying = isPreviewPlaying,
                        onPreviewBell = onPreviewBell,
                        onStopPreview = onStopPreview,
                    )
            }

            if (spec is StageSpec.Timed || spec is StageSpec.Count) {
                PranicWaveEditor(
                    sequenceId = sequenceId,
                    spec = spec,
                    onWaveEnabledChange = onWaveEnabledChange,
                    onWaveChange = onWaveChange,
                    onAutoCountChange = onAutoCountChange,
                    wavePreviewElapsedMs = wavePreviewElapsedMs,
                    onPreviewWave = onPreviewWave,
                    onStopWavePreview = onStopWavePreview,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.zenMinTouchTarget().testTag("spec_undo")) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null)
                    Text(stringResource(R.string.editor_undo), modifier = Modifier.padding(start = 8.dp))
                }
                TextButton(onClick = onDismiss, modifier = Modifier.zenMinTouchTarget()) {
                    Text(stringResource(R.string.sheet_done))
                }
            }
        }
    }
}

/** Four kinds no longer fit one segmented row at 200 % font scale, so they wrap as chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StageKindPicker(
    selected: StageKind,
    onKindChange: (StageKind) -> Unit,
    canChooseRounds: Boolean = true,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StageKind.entries.forEach { kind ->
            FilterChip(
                shape = CircleShape,
                selected = selected == kind,
                onClick = { onKindChange(kind) },
                enabled = kind != StageKind.ROUNDS || canChooseRounds,
                label = {
                    Text(
                        stringResource(
                            when (kind) {
                                StageKind.TIMED -> R.string.spec_kind_timed
                                StageKind.COUNT -> R.string.spec_kind_count
                                StageKind.OPEN_HORIZON -> R.string.spec_kind_open
                                StageKind.ROUNDS -> R.string.spec_kind_rounds
                            },
                        ),
                    )
                },
                modifier = Modifier.zenMinTouchTarget().semantics { role = Role.RadioButton }.testTag("spec_kind_${kind.name}"),
            )
        }
    }
}

/**
 * Repeat block: the steps of one round (name + length), how many rounds, the break between rounds
 * and the bell that marks each change. The stage's own bell (on the stage row) rings after the
 * last round.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoundsSpecEditor(
    spec: StageSpec.Rounds,
    onSpecChange: (StageSpec) -> Unit,
    playedStagesAllowed: Int = SequenceRules.PLAYED_STAGES_MAX,
    mutedOutput: AudioOutput? = null,
    isPreviewPlaying: Boolean = false,
    onPreviewBell: (Bell) -> Unit = {},
    onStopPreview: () -> Unit = {},
) {
    fun withSteps(steps: List<RoundStep>) = onSpecChange(spec.copy(steps = steps))

    // A sit plays at most SequenceRules.PLAYED_STAGES_MAX stages once Repeat blocks are unrolled.
    fun fits(candidate: StageSpec.Rounds) = candidate.playedStages <= playedStagesAllowed
    val canAddStep = fits(spec.copy(steps = spec.steps + RoundStep("", RoundsRules.DEFAULT_STEP)))
    val canAddRound = fits(spec.copy(rounds = spec.rounds + 1))
    val canAddRest = fits(spec.copy(restBetween = spec.restBetween.stepUp(RoundsRules.REST_MAX, finest = ROUNDS_STEP_S)))

    Column(
        modifier = Modifier.testTag("rounds_editor"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionLabel(stringResource(R.string.spec_rounds_steps))
        spec.steps.forEachIndexed { index, step ->
            val number = index + 1
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.testTag("rounds_step_$index")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = step.name,
                        onValueChange = { name -> withSteps(spec.steps.toMutableList().apply { set(index, step.copy(name = name)) }) },
                        label = { Text(stringResource(R.string.spec_rounds_step_name, number)) },
                        placeholder = { Text(stringResource(R.string.spec_rounds_step_placeholder, number)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("rounds_step_name_$index"),
                    )
                    IconButton(
                        onClick = { withSteps(spec.steps.toMutableList().apply { removeAt(index) }) },
                        enabled = spec.steps.size > RoundsRules.STEPS_MIN,
                        modifier = Modifier.zenMinTouchTarget().testTag("rounds_step_remove_$index"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.spec_rounds_remove_step, number))
                    }
                }
                val lengthLabel = stringResource(R.string.spec_rounds_step_length, step.name.trim().ifBlank { stringResource(R.string.spec_rounds_step_placeholder, number) })
                Stepper(
                    value = formatClock(step.duration),
                    label = lengthLabel,
                    canDecrement = step.duration > RoundsRules.STEP_MIN,
                    canIncrement = step.duration < RoundsRules.STEP_MAX,
                    onDecrement = { withSteps(spec.steps.toMutableList().apply { set(index, step.copy(duration = step.duration.stepDown(RoundsRules.STEP_MIN, finest = 1L))) }) },
                    onIncrement = { withSteps(spec.steps.toMutableList().apply { set(index, step.copy(duration = step.duration.stepUp(RoundsRules.STEP_MAX, finest = 1L))) }) },
                    modifier = Modifier.testTag("rounds_step_length_$index"),
                )
                PresetChips(
                    presets = RoundsRules.STEP_PRESETS,
                    selected = step.duration,
                    onSelect = { preset -> withSteps(spec.steps.toMutableList().apply { set(index, step.copy(duration = preset)) }) },
                    tagPrefix = "rounds_step_preset_${index}_",
                )
            }
        }
        if (spec.steps.size < RoundsRules.STEPS_MAX) {
            OutlinedButton(
                onClick = { withSteps(spec.steps + RoundStep("", RoundsRules.DEFAULT_STEP)) },
                enabled = canAddStep,
                modifier = Modifier.zenMinTouchTarget().testTag("rounds_add_step"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Text(stringResource(R.string.spec_rounds_add_step), modifier = Modifier.padding(start = 8.dp))
            }
        }

        HorizontalDivider()
        val roundsLabel = stringResource(R.string.spec_rounds_count)
        SectionLabel(roundsLabel)
        Stepper(
            value = spec.rounds.toString(),
            label = roundsLabel,
            canDecrement = spec.rounds > RoundsRules.ROUNDS_MIN,
            canIncrement = spec.rounds < RoundsRules.ROUNDS_MAX && canAddRound,
            onDecrement = { onSpecChange(spec.copy(rounds = (spec.rounds - 1).coerceAtLeast(RoundsRules.ROUNDS_MIN))) },
            onIncrement = { onSpecChange(spec.copy(rounds = (spec.rounds + 1).coerceAtMost(RoundsRules.ROUNDS_MAX))) },
            modifier = Modifier.testTag("rounds_count"),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RoundsRules.ROUNDS_PRESETS.forEach { preset ->
                FilterChip(
                    shape = CircleShape,
                    selected = spec.rounds == preset,
                    onClick = { onSpecChange(spec.copy(rounds = preset)) },
                    enabled = spec.rounds == preset || fits(spec.copy(rounds = preset)),
                    label = { Text(preset.toString()) },
                    modifier = Modifier.zenMinTouchTarget(),
                )
            }
        }
        if (!canAddRound || !canAddStep || !canAddRest) {
            Text(
                stringResource(R.string.spec_rounds_cap, SequenceRules.PLAYED_STAGES_MAX),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("rounds_cap_note"),
            )
        }

        val restLabel = stringResource(R.string.spec_rounds_rest)
        SectionLabel(restLabel)
        Stepper(
            value = if (spec.restBetween > Duration.ZERO) formatClock(spec.restBetween) else stringResource(R.string.spec_rounds_rest_off),
            label = restLabel,
            canDecrement = spec.restBetween > Duration.ZERO,
            canIncrement = spec.restBetween < RoundsRules.REST_MAX && canAddRest,
            onDecrement = { onSpecChange(spec.copy(restBetween = spec.restBetween.stepDown(Duration.ZERO, finest = ROUNDS_STEP_S))) },
            onIncrement = { onSpecChange(spec.copy(restBetween = spec.restBetween.stepUp(RoundsRules.REST_MAX, finest = ROUNDS_STEP_S))) },
            modifier = Modifier.testTag("rounds_rest"),
        )
        PresetChips(
            presets = RoundsRules.REST_PRESETS,
            selected = spec.restBetween,
            onSelect = { onSpecChange(spec.copy(restBetween = it)) },
            tagPrefix = "rounds_rest_preset_",
            zeroLabel = stringResource(R.string.spec_rounds_rest_off),
            isEnabled = { preset -> fits(spec.copy(restBetween = preset)) },
        )

        Text(
            stringResource(R.string.spec_rounds_total, formatClock(spec.roundDuration), formatClock(spec.totalDuration)),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("rounds_total"),
        )

        HorizontalDivider()
        SectionLabel(stringResource(R.string.spec_rounds_step_bell))
        Text(
            stringResource(R.string.spec_rounds_step_bell_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SoundChips(selected = spec.stepBell.soundId, onSelect = { onSpecChange(spec.copy(stepBell = spec.stepBell.copy(soundId = it))) })
        BellPreviewButton(
            isPlaying = isPreviewPlaying,
            onPreview = { onPreviewBell(spec.stepBell) },
            onStop = onStopPreview,
            modifier = Modifier.testTag("rounds_step_bell_preview"),
        )
        if (mutedOutput != null) MutedOutputWarning(mutedOutput)
        SwitchRow(
            title = stringResource(R.string.bell_vibrate),
            checked = spec.stepBell.vibrate,
            onCheckedChange = { onSpecChange(spec.copy(stepBell = spec.stepBell.copy(vibrate = it))) },
            modifier = Modifier.testTag("rounds_step_bell_vibrate"),
        )
        SwitchRow(
            title = stringResource(R.string.bell_ears_sealed),
            subtitle = stringResource(R.string.bell_ears_sealed_hint),
            checked = spec.stepBell.earsSealed,
            onCheckedChange = { onSpecChange(spec.copy(stepBell = spec.stepBell.copy(earsSealed = it))) },
        )
    }
}

/**
 * The step size at [seconds]: [finest] below 10 s (1 s for a Repeat step, so 2–4 s steps are
 * possible), 5 s below a minute, 30 s below ten minutes, then a minute, so long steps take few taps.
 */
private fun stepSizeAt(seconds: Long, finest: Long): Long = when {
    seconds < 10L -> finest
    seconds < 60L -> 5L
    seconds < 600L -> 30L
    else -> 60L
}

/** One step down, snapping to the grid of the range it lands in, within [floor]. */
private fun Duration.stepDown(floor: Duration, finest: Long): Duration {
    val s = inWholeSeconds
    val step = stepSizeAt((s - 1).coerceAtLeast(0L), finest)
    val next = if (s % step == 0L) s - step else s - s % step
    return next.seconds.coerceAtLeast(floor)
}

/** One step up, snapping to the grid of the range it starts in, within [ceiling]. */
private fun Duration.stepUp(ceiling: Duration, finest: Long): Duration {
    val s = inWholeSeconds
    val step = stepSizeAt(s, finest)
    return (s - s % step + step).seconds.coerceAtMost(ceiling)
}

private const val ROUNDS_STEP_S = 5L

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetChips(
    presets: List<Duration>,
    selected: Duration,
    onSelect: (Duration) -> Unit,
    tagPrefix: String,
    zeroLabel: String? = null,
    isEnabled: (Duration) -> Boolean = { true },
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.forEach { preset ->
            FilterChip(
                shape = CircleShape,
                selected = selected == preset,
                onClick = { onSelect(preset) },
                enabled = selected == preset || isEnabled(preset),
                label = { Text(if (preset == Duration.ZERO && zeroLabel != null) zeroLabel else formatClock(preset)) },
                modifier = Modifier.zenMinTouchTarget().testTag("$tagPrefix${preset.inWholeSeconds}"),
            )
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
                    shape = CircleShape,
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
                    shape = CircleShape,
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

        if (SadhanaScaler.isScalableCount(spec.targetCount)) DepthCountsEditor(spec = spec, onSpecChange = onSpecChange)
    }
}

/** Per-stage Short / Deep bead targets for the Sadhana Depth Dial (plan 0003 §2.1); `null` = auto. */
@Composable
private fun DepthCountsEditor(
    spec: StageSpec.Count,
    onSpecChange: (StageSpec) -> Unit,
) {
    Column(modifier = Modifier.testTag("depth_counts_editor"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(stringResource(R.string.spec_depth_title))
        Text(
            stringResource(R.string.spec_depth_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val shortValue = SadhanaScaler.targetFor(spec, SadhanaDepth.SHORT)
        DepthCountRow(
            label = stringResource(R.string.spec_depth_short),
            value = shortValue,
            isAuto = spec.shortCount == null,
            autoLabel = stringResource(R.string.spec_depth_auto_short),
            canDecrement = shortValue > SequenceRules.COUNT_MIN,
            canIncrement = shortValue < spec.targetCount,
            onValue = { onSpecChange(spec.copy(shortCount = it.coerceIn(SequenceRules.COUNT_MIN, spec.targetCount))) },
            onAuto = { onSpecChange(spec.copy(shortCount = null)) },
            tag = "depth_short",
        )
        val deepValue = SadhanaScaler.targetFor(spec, SadhanaDepth.DEEP)
        DepthCountRow(
            label = stringResource(R.string.spec_depth_deep),
            value = deepValue,
            isAuto = spec.deepCount == null,
            autoLabel = stringResource(R.string.spec_depth_auto_deep),
            canDecrement = deepValue > spec.targetCount,
            canIncrement = deepValue < SequenceRules.COUNT_MAX,
            onValue = { onSpecChange(spec.copy(deepCount = it.coerceIn(spec.targetCount, SequenceRules.COUNT_MAX))) },
            onAuto = { onSpecChange(spec.copy(deepCount = null)) },
            tag = "depth_deep",
        )
    }
}

@Composable
private fun DepthCountRow(
    label: String,
    value: Int,
    isAuto: Boolean,
    autoLabel: String,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onValue: (Int) -> Unit,
    onAuto: () -> Unit,
    tag: String,
) {
    val controls: @Composable () -> Unit = {
        Stepper(
            value = value.toString(),
            label = label,
            canDecrement = canDecrement,
            canIncrement = canIncrement,
            onDecrement = { onValue(value - 1) },
            onIncrement = { onValue(value + 1) },
        )
        FilterChip(
            shape = CircleShape,
            selected = isAuto,
            onClick = onAuto,
            label = { Text(stringResource(R.string.spec_depth_auto)) },
            modifier = Modifier.zenMinTouchTarget().semantics { contentDescription = autoLabel }.testTag("${tag}_auto"),
        )
    }
    if (isLargeFontScale()) {
        // At a large font the label above leaves the stepper and chip a full line of their own.
        Column(modifier = Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { controls() }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            controls()
        }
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

/** Phase-linked Wave Sculptor & accessible numeric editor (plan 0004 §3.5, §6.3, U2.3). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PranicWaveEditor(
    sequenceId: Long,
    spec: StageSpec,
    onWaveEnabledChange: (Boolean) -> Unit,
    onWaveChange: (PranicWaveConfig) -> Unit,
    onAutoCountChange: (Boolean) -> Unit,
    wavePreviewElapsedMs: Long? = null,
    onPreviewWave: (PranicWaveConfig) -> Unit = {},
    onStopWavePreview: () -> Unit = {},
) {
    val wave = spec.waveConfig
    var linkInhaleExhale by rememberSaveable { mutableStateOf(true) }
    var showEvolutionGhost by rememberSaveable { mutableStateOf(false) }
    val isAuditioning = wavePreviewElapsedMs != null
    val currentWave by rememberUpdatedState(wave)
    val currentPreview by rememberUpdatedState(onPreviewWave)
    val currentStop by rememberUpdatedState(onStopWavePreview)

    Column(
        modifier = Modifier.testTag("wave_editor"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HorizontalDivider()
        SwitchRow(
            title = stringResource(R.string.spec_wave_title),
            subtitle = stringResource(R.string.spec_wave_hint),
            checked = wave != null,
            onCheckedChange = onWaveEnabledChange,
            modifier = Modifier.testTag("wave_switch"),
        )
        if (wave == null) return@Column

        Text(
            stringResource(if (isLargeFontScale()) R.string.wave_use_sliders else R.string.wave_drag_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val transferred = dev.zen.feature.sequences.domain.CadenceTransfer.peek(sequenceId)
        if (transferred != null) {
            TextButton(
                onClick = {
                    val half = transferred.coerceIn(PranicWaveRules.BREATH_MS_MIN, PranicWaveRules.BREATH_MS_MAX)
                    onWaveChange(wave.copy(inhaleMs = half / 2, exhaleMs = half / 2, crownHoldMs = 0L, rootHoldMs = 0L))
                    dev.zen.feature.sequences.domain.CadenceTransfer.clear(sequenceId)
                },
                modifier = Modifier.testTag("wave_use_cadence"),
            ) { Text("Use final rhythm") }
        }
        WaveSculptorCanvas(
            timing = wave.toTiming(),
            linkInhaleExhale = linkInhaleExhale,
            onTimingChange = { timing ->
                onWaveChange(
                    wave.copy(
                        inhaleMs = timing.inhaleMs,
                        crownHoldMs = timing.crownHoldMs,
                        exhaleMs = timing.exhaleMs,
                        rootHoldMs = timing.rootHoldMs,
                    ),
                )
            },
            showEvolutionGhost = showEvolutionGhost,
            previewElapsedMs = wavePreviewElapsedMs,
            minBreathMs = PranicWaveRules.BREATH_MS_MIN,
            maxBreathMs = PranicWaveRules.BREATH_MS_MAX,
            minHoldMs = PranicWaveRules.HOLD_MS_MIN,
            maxHoldMs = PranicWaveRules.HOLD_MS_MAX,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                shape = CircleShape,
                selected = linkInhaleExhale,
                onClick = { linkInhaleExhale = !linkInhaleExhale },
                label = { Text(stringResource(R.string.wave_link_ratio)) },
                modifier = Modifier.zenMinTouchTarget().testTag("wave_link_ratio"),
            )
            FilterChip(
                shape = CircleShape,
                selected = showEvolutionGhost,
                onClick = { showEvolutionGhost = !showEvolutionGhost },
                label = { Text(stringResource(R.string.wave_evolution_ghost_toggle)) },
                modifier = Modifier.zenMinTouchTarget().testTag("wave_evolution_ghost_toggle"),
            )
        }

        if (showEvolutionGhost) {
            Text(
                text = stringResource(R.string.wave_evolution_ghost_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("wave_evolution_ghost_note"),
            )
        }

        // Press-and-hold preview (120 ms fade on release) + accessible Start/Stop toggle on click (plan 0004 §3.5).
        androidx.compose.material3.Button(
            onClick = {
                if (isAuditioning) currentStop() else currentWave?.let { currentPreview(it) }
            },
            modifier =
            Modifier
                .fillMaxWidth()
                .zenMinTouchTarget()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        currentWave?.let { currentPreview(it) }
                        try {
                            do {
                                val event = awaitPointerEvent()
                            } while (event.changes.any { it.pressed })
                        } finally {
                            currentStop()
                        }
                    }
                }
                .testTag("wave_hear_cycle"),
        ) {
            Icon(
                imageVector = if (isAuditioning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = null,
            )
            Text(
                text =
                stringResource(
                    if (isAuditioning) R.string.wave_stop_cycle_preview else R.string.wave_hear_one_cycle,
                ),
                modifier = Modifier.padding(start = 8.dp),
            )
        }

        SectionLabel(stringResource(R.string.spec_wave_presets))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WavePreset.entries.forEach { preset ->
                FilterChip(
                    shape = CircleShape,
                    selected = preset.matches(wave),
                    onClick = { onWaveChange(preset.applyTo(wave)) },
                    label = { Text(stringResource(preset.labelRes())) },
                    modifier = Modifier.zenMinTouchTarget().testTag("wave_preset_${preset.name}"),
                )
            }
        }

        HorizontalDivider()
        Text(stringResource(R.string.wave_exact_values_heading), style = PracticeHeading)
        val breathRange = PranicWaveRules.BREATH_MS_MIN.toSeconds()..PranicWaveRules.BREATH_MS_MAX.toSeconds()
        val holdRange = PranicWaveRules.HOLD_MS_MIN.toSeconds()..PranicWaveRules.HOLD_MS_MAX.toSeconds()
        SecondsSlider(R.string.spec_wave_inhale, wave.inhaleMs, breathRange, "wave_inhale") { newInhale ->
            val updated =
                WaveSculptorMath.applyInhaleChange(
                    current = wave.toTiming(),
                    newInhaleMs = newInhale,
                    linkRatio = linkInhaleExhale,
                    minBreathMs = PranicWaveRules.BREATH_MS_MIN,
                    maxBreathMs = PranicWaveRules.BREATH_MS_MAX,
                )
            onWaveChange(wave.copy(inhaleMs = updated.inhaleMs, exhaleMs = updated.exhaleMs))
        }
        SecondsSlider(R.string.spec_wave_crown_hold, wave.crownHoldMs, holdRange, "wave_crown_hold") { onWaveChange(wave.copy(crownHoldMs = it)) }
        SecondsSlider(R.string.spec_wave_exhale, wave.exhaleMs, breathRange, "wave_exhale") { newExhale ->
            val updated =
                WaveSculptorMath.applyExhaleChange(
                    current = wave.toTiming(),
                    newExhaleMs = newExhale,
                    linkRatio = linkInhaleExhale,
                    minBreathMs = PranicWaveRules.BREATH_MS_MIN,
                    maxBreathMs = PranicWaveRules.BREATH_MS_MAX,
                )
            onWaveChange(wave.copy(inhaleMs = updated.inhaleMs, exhaleMs = updated.exhaleMs))
        }
        SecondsSlider(R.string.spec_wave_root_hold, wave.rootHoldMs, holdRange, "wave_root_hold") { onWaveChange(wave.copy(rootHoldMs = it)) }

        HorizontalDivider()
        Text(stringResource(R.string.wave_evolution_heading), style = PracticeHeading)
        WaveSlider(
            label = stringResource(R.string.spec_wave_slowing),
            valueText = stringResource(R.string.spec_wave_slowing_value, String.format(Locale.ROOT, "%.1f", wave.lengtheningPctPerSixCycles)),
            value = wave.lengtheningPctPerSixCycles,
            range = PranicWaveRules.LENGTHENING_PCT_MIN..PranicWaveRules.LENGTHENING_PCT_MAX,
            stepSize = PCT_STEP,
            tag = "wave_slowing",
            onValueChange = { onWaveChange(wave.copy(lengtheningPctPerSixCycles = it)) },
        )
        WaveSlider(
            label = stringResource(R.string.spec_wave_max_scale),
            valueText = stringResource(R.string.spec_wave_max_scale_value, String.format(Locale.ROOT, "%.2f", wave.maxScaleFactor)),
            value = wave.maxScaleFactor,
            range = PranicWaveRules.MAX_SCALE_MIN..PranicWaveRules.MAX_SCALE_MAX,
            stepSize = SCALE_STEP,
            tag = "wave_max_scale",
            onValueChange = { onWaveChange(wave.copy(maxScaleFactor = it)) },
        )

        SectionLabel(stringResource(R.string.spec_wave_modality))
        SingleChoiceRow(
            options = WaveModality.entries,
            selected = wave.modality,
            onSelect = { onWaveChange(wave.copy(modality = it)) },
            label = { modality ->
                stringResource(
                    when (modality) {
                        WaveModality.HARMONIC_AUDIO -> R.string.wave_modality_tone
                        WaveModality.HAPTIC -> R.string.wave_modality_haptic
                        WaveModality.BOTH -> R.string.wave_modality_both
                    },
                )
            },
            optionModifier = { Modifier.testTag("wave_modality_${it.name}") },
        )
        if (Trials.HARMONIC) {
            SwitchRow(
                title = "Harmonic lock",
                subtitle = "Snap the breath tone to this stage’s closing bowl.",
                checked = wave.harmonicLock,
                onCheckedChange = { onWaveChange(wave.copy(harmonicLock = it)) },
                modifier = Modifier.testTag("wave_harmonic_lock"),
            )
        }

        if (spec is StageSpec.Count) {
            SectionLabel(stringResource(R.string.wave_count_authority_label))
            SwitchRow(
                title = stringResource(R.string.spec_wave_auto_count),
                subtitle = stringResource(R.string.spec_wave_auto_count_hint),
                checked = spec.autoCountFromWave,
                onCheckedChange = onAutoCountChange,
                modifier = Modifier.testTag("wave_auto_count_switch"),
            )
        }
    }
}

/** A 0.5 s-step slider for one phase of the wave. */
@Composable
private fun SecondsSlider(
    labelRes: Int,
    valueMs: Long,
    range: ClosedFloatingPointRange<Float>,
    tag: String,
    onValueChange: (Long) -> Unit,
) {
    WaveSlider(
        label = stringResource(labelRes),
        valueText = stringResource(R.string.spec_wave_seconds, String.format(Locale.ROOT, "%.1f", valueMs.toSeconds())),
        value = valueMs.toSeconds(),
        range = range,
        stepSize = SECONDS_STEP,
        tag = tag,
        onValueChange = { onValueChange((it * 1_000f).roundToLong()) },
    )
}

/** Labelled slider; TalkBack reads the label and the formatted value instead of a raw fraction. */
@Composable
private fun WaveSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    stepSize: Float,
    tag: String,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(valueText, style = MaterialTheme.typography.titleMedium)
        }
        val steps = ((range.endInclusive - range.start) / stepSize).roundToInt() - 1
        Slider(
            value = value.coerceIn(range),
            onValueChange = { raw ->
                val snapped = range.start + ((raw - range.start) / stepSize).roundToInt() * stepSize
                onValueChange(snapped.coerceIn(range))
            },
            valueRange = range,
            steps = steps.coerceAtLeast(0),
            modifier =
            Modifier
                .fillMaxWidth()
                .testTag(tag)
                .semantics {
                    contentDescription = label
                    stateDescription = valueText
                },
        )
    }
}

private fun WavePreset.labelRes(): Int = when (this) {
    WavePreset.GENTLE -> R.string.wave_preset_gentle
    WavePreset.KRIYA -> R.string.wave_preset_kriya
    WavePreset.DEEP -> R.string.wave_preset_deep
}

private fun Long.toSeconds(): Float = this / 1_000f

private const val SECONDS_STEP = 0.5f
private const val PCT_STEP = 0.5f
private const val SCALE_STEP = 0.05f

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
    // However the sheet goes (a rotation recreates the screen without it), its preview goes with it.
    val currentStopPreview by rememberUpdatedState(onStopPreview)
    DisposableEffect(Unit) { onDispose { currentStopPreview() } }
    ZenModalBottomSheet(onDismissRequest = dismiss) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .testTag("bell_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, style = PracticeHeading)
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
    modifier: Modifier = Modifier.testTag("bell_preview"),
) {
    OutlinedButton(
        onClick = if (isPlaying) onStop else onPreview,
        modifier = Modifier.zenMinTouchTarget().then(modifier),
    ) {
        Icon(if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
        Text(
            stringResource(if (isPlaying) R.string.bell_preview_stop else R.string.bell_preview),
            modifier = Modifier.padding(start = 8.dp),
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
                shape = CircleShape,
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
    // The whole row is one switch: a large touch target, read by TalkBack as "title, subtitle, on/off".
    Row(
        modifier =
        modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = PracticeHeading)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null)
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
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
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
    return copy(
        targetCount = clamped,
        milestoneEvery = milestoneEvery.coerceAtMost(clamped),
        // Custom depth targets stay on their side of the saved target.
        shortCount = shortCount?.coerceAtMost(clamped),
        deepCount = deepCount?.coerceAtLeast(clamped),
    )
}

private const val REFRACTORY_STEP_MS = 500L
