package dev.zen.feature.liminal.ui.calibration

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.audio.BellCatalog
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.LightPolicy
import dev.zen.core.common.ThemeMode
import dev.zen.core.designsystem.component.InstrumentAxis
import dev.zen.core.designsystem.component.KeepScreenOnEffect
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.PracticeTitle
import dev.zen.core.designsystem.component.ScreenBrightnessEffect
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.AcousticLevels
import dev.zen.feature.liminal.domain.AudibilityBracketResult
import dev.zen.feature.liminal.domain.CalibrationLadder
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.ui.formatDb
import dev.zen.feature.liminal.ui.formatPercent

@Composable
fun CalibrationRouteScreen(
    viewModel: CalibrationViewModel,
    onDone: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    VolumeKeysAdjust(state.profile?.audioOutput)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onStop() }
    LaunchedEffect(state.phase) {
        if (state.phase != CalibrationPhase.Saved) return@LaunchedEffect
        val profile = state.profile
        if (profile != null) {
            val band = dev.zen.core.common.AcousticHorizon.bandHz(
                dev.zen.core.audio.BellCatalog.fundamentalHz(profile.totemSoundId),
            )
            val level = dev.zen.feature.liminal.ui.bedside.measureRoom(context, band.first, band.second)
            if (level != null) viewModel.storeBand(level)
        }
        onDone()
    }
    // Back during the ladder stops it first; a second Back leaves.
    BackHandler(enabled = state.running) { viewModel.reset() }
    CalibrationScreen(
        state = state,
        onStart = viewModel::start,
        onTap = viewModel::onTap,
        onPreview = viewModel::previewCaptured,
        onSave = viewModel::save,
        onRetry = viewModel::reset,
        onUseLoudest = viewModel::useLoudest,
        onCancel = onDone,
        onSelectPlacement = viewModel::selectPlacement,
        onStartSecondPass = viewModel::startSecondPass,
    )
}

/**
 * Floor Finder (plan 0004 §3.6, U2.3).
 * Always closed `#000000` + Night-safe amber: the listener is in a dark bedroom.
 */
@Composable
fun CalibrationScreen(
    state: CalibrationUiState,
    onStart: () -> Unit,
    onTap: () -> Unit,
    onPreview: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onUseLoudest: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectPlacement: (PlacementMode) -> Unit = {},
    onStartSecondPass: () -> Unit = {},
) {
    ZenTheme(themeMode = ThemeMode.NIGHT_AMBER, lightPolicy = LightPolicy.NIGHT_SAFE) {
        KeepScreenOnEffect(state.running)
        ScreenBrightnessEffect(dimmed = state.running)
        Box(
            modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("calibration_screen"),
        ) {
            when (val phase = state.phase) {
                CalibrationPhase.Ready, CalibrationPhase.Saved ->
                    Instructions(
                        state = state,
                        onStart = onStart,
                        onCancel = onCancel,
                        onSelectPlacement = onSelectPlacement,
                    )

                CalibrationPhase.LeadIn, is CalibrationPhase.Playing -> Listening(onTap = onTap)

                is CalibrationPhase.Captured ->
                    Captured(
                        state = state,
                        levelDb = phase.levelDb,
                        onPreview = onPreview,
                        onSave = onSave,
                        onRetry = onRetry,
                        onStartSecondPass = onStartSecondPass,
                    )

                CalibrationPhase.Exhausted -> Exhausted(onRetry = onRetry, onUseLoudest = onUseLoudest)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Instructions(
    state: CalibrationUiState,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onSelectPlacement: (PlacementMode) -> Unit,
) {
    val profile = state.profile
    val streamName =
        when (profile?.audioOutput ?: AudioOutput.ALARM) {
            AudioOutput.ALARM -> stringResource(R.string.profile_output_alarm)
            AudioOutput.MEDIA -> stringResource(R.string.profile_output_media)
        }
    Column(
        modifier =
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = ZenDimens.ScreenPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Title(stringResource(R.string.calibration_title))
            if (state.routeChangedDuringRun) {
                Text(
                    text = stringResource(R.string.calibration_route_changed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("calibration_route_changed"),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.calibration_route_label, state.audioRoute.label, streamName),
                    style = ZenTheme.typographyTokens.secondaryReadable,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag("calibration_route_summary"),
                )
                if (profile != null) {
                    Text(
                        text = stringResource(R.string.calibration_tone_label, BellCatalog.displayName(profile.totemSoundId)),
                        style = ZenTheme.typographyTokens.secondaryReadable,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("calibration_tone_summary"),
                    )
                }
                if (state.streamStep.max > 0) {
                    Text(
                        text = stringResource(R.string.calibration_volume_now, state.streamStep.current, state.streamStep.max),
                        style = PracticeHeading,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("calibration_stream_step"),
                    )
                }
            }
            InstrumentAxis()
            Text(
                text = stringResource(R.string.calibration_placement_label),
                style = ZenTheme.typographyTokens.instrumentLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlacementMode.entries.forEach { mode ->
                    val label =
                        stringResource(
                            when (mode) {
                                PlacementMode.MATTRESS_PILLOW -> R.string.setup_placement_mattress
                                PlacementMode.NIGHTSTAND -> R.string.setup_placement_nightstand
                            },
                        )
                    FilterChip(
                        shape = CircleShape,
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.onBackground,
                            selectedLabelColor = MaterialTheme.colorScheme.background,
                        ),
                        selected = state.placement == mode,
                        onClick = { onSelectPlacement(mode) },
                        label = { Text(label) },
                        modifier = Modifier.zenMinTouchTarget().testTag("calibration_placement_${mode.name}"),
                    )
                }
            }
            HorizontalDivider()
            listOf(
                R.string.calibration_step_place,
                R.string.calibration_step_volume,
                R.string.calibration_step_lie_down,
                R.string.calibration_step_tap,
            ).forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("0${index + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
                    Body(stringResource(step))
                }
            }
            Text(
                text = stringResource(R.string.calibration_dbfs_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("calibration_dbfs_note"),
            )
        }
        // Keep the primary listening action pinned at the bottom so long instructions or 200% type never push it off-screen.
        PracticeButton(
            label = stringResource(R.string.calibration_start),
            onClick = onStart,
            enabled = state.profile != null,
            modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_start"),
        )
        TextButton(onClick = onCancel, modifier = Modifier.zenMinTouchTarget()) {
            Text(stringResource(R.string.cd_back))
        }
    }
}

/**
 * Pure black full-screen "I hear it" target (plan 0004 §3.6).
 * No animated sound meter telling the listener when they ought to hear something.
 */
@Composable
private fun Listening(onTap: () -> Unit) {
    val label = stringResource(R.string.calibration_tap_label)
    Box(
        modifier =
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = label,
                onClick = onTap,
            ).testTag("calibration_tap_area"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.calibration_listening),
            style = PracticeHeading,
            color = ZenTheme.colors.veilContent,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(32.dp),
        )
    }
}

@Composable
private fun Captured(
    state: CalibrationUiState,
    levelDb: Float,
    onPreview: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onStartSecondPass: () -> Unit,
) {
    val boost = state.profile?.cueBoostDb ?: AcousticLevels.DEFAULT_BOOST_DB
    val cueDb = AcousticLevels.cueLevelDb(levelDb, boost)
    Page {
        Title(stringResource(R.string.calibration_captured_title))
        Text(
            text = stringResource(R.string.calibration_captured_value, formatDb(levelDb), formatPercent(levelDb)),
            style = PracticeTitle,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("calibration_captured").semantics { liveRegion = LiveRegionMode.Polite },
        )
        ThresholdNotchTrack(
            levelDb = levelDb,
            bracket = state.bracket,
            modifier = Modifier.fillMaxWidth().testTag("calibration_threshold_notch"),
        )
        Body(stringResource(R.string.calibration_captured_cue, formatDb(cueDb), formatDb(boost, signed = true)))
        val bracket = state.bracket
        if (bracket != null) {
            if (bracket.diverged) {
                Text(
                    text = stringResource(R.string.calibration_bracket_diverged),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("calibration_bracket_diverged"),
                )
            } else {
                Text(
                    text =
                    stringResource(
                        R.string.calibration_bracket_stable,
                        formatDb(bracket.quieterFloorDb),
                        formatDb(bracket.louderFloorDb),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("calibration_bracket"),
                )
            }
        }
        OutlinedButton(onClick = onPreview, modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_preview")) {
            Text(stringResource(R.string.calibration_preview))
        }
        if (bracket == null) {
            OutlinedButton(
                onClick = onStartSecondPass,
                modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_second_pass"),
            ) {
                Text(stringResource(R.string.calibration_second_pass))
            }
        }
        PracticeButton(stringResource(R.string.calibration_save), onSave, Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_save"))
        TextButton(onClick = onRetry, modifier = Modifier.zenMinTouchTarget().testTag("calibration_retry")) {
            Text(stringResource(R.string.calibration_retry))
        }
    }
}

/** Single horizontal threshold notch across the −54 to −6 dBFS ladder (plan 0004 §3.6). */
@Composable
private fun ThresholdNotchTrack(
    levelDb: Float,
    bracket: AudibilityBracketResult?,
    modifier: Modifier = Modifier,
) {
    val minDb = CalibrationLadder.stepsDb.first()
    val maxDb = CalibrationLadder.stepsDb.last()
    val axisColor = ZenTheme.colors.hairline
    val accentColor = MaterialTheme.colorScheme.primary
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            modifier =
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clearAndSetSemantics {},
        ) {
            val cy = size.height / 2f
            val pad = 8.dp.toPx()
            val span = (size.width - pad * 2f).coerceAtLeast(1f)
            fun xForDb(db: Float): Float {
                val fraction = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
                return pad + fraction * span
            }
            drawLine(color = axisColor, start = Offset(pad, cy), end = Offset(size.width - pad, cy), strokeWidth = 1f)
            if (bracket != null) {
                val x1 = xForDb(bracket.quieterFloorDb)
                val x2 = xForDb(bracket.louderFloorDb)
                drawLine(
                    color = accentColor.copy(alpha = 0.65f),
                    start = Offset(x1, cy),
                    end = Offset(x2, cy),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            CalibrationLadder.stepsDb.forEachIndexed { index, db ->
                val x = xForDb(db)
                val tick = if (index % 4 == 0) 6.dp.toPx() else 3.dp.toPx()
                drawLine(axisColor, Offset(x, cy - tick), Offset(x, cy + tick), 1.dp.toPx())
            }
            val notchX = xForDb(levelDb)
            drawLine(
                color = accentColor,
                start = Offset(notchX, cy - 9.dp.toPx()),
                end = Offset(notchX, cy + 9.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("−54 dBFS", style = ZenTheme.typographyTokens.labelMono, color = labelColor)
            Text("−6 dBFS", style = ZenTheme.typographyTokens.labelMono, color = labelColor)
        }
    }
}

@Composable
private fun Exhausted(onRetry: () -> Unit, onUseLoudest: () -> Unit) {
    Page {
        Title(stringResource(R.string.calibration_exhausted_title))
        Body(stringResource(R.string.calibration_exhausted_body))
        PracticeButton(stringResource(R.string.calibration_retry), onRetry, Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_retry"))
        OutlinedButton(onClick = onUseLoudest, modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_use_loudest")) {
            Text(stringResource(R.string.calibration_use_loudest))
        }
    }
}

@Composable
private fun Page(content: @Composable () -> Unit) {
    Column(
        modifier =
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ZenDimens.ScreenPadding, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        content()
    }
}

@Composable
private fun Title(text: String) {
    Text(text = text, style = PracticeTitle, color = MaterialTheme.colorScheme.onBackground)
}

@Composable
private fun Body(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
