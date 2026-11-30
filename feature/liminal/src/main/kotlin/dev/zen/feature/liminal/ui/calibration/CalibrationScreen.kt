package dev.zen.feature.liminal.ui.calibration

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.common.ThemeMode
import dev.zen.core.designsystem.component.ScreenBrightnessEffect
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.AcousticLevels
import dev.zen.feature.liminal.ui.formatDb
import dev.zen.feature.liminal.ui.formatPercent

@Composable
fun CalibrationRouteScreen(
    viewModel: CalibrationViewModel,
    onDone: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshStreamStep() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onStop() }
    LaunchedEffect(state.phase) { if (state.phase == CalibrationPhase.Saved) onDone() }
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
    )
}

/** Always `#000000` + 590 nm amber, whatever the app theme: the listener is in a dark bedroom. */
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
) {
    ZenTheme(themeMode = ThemeMode.NIGHT_AMBER) {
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
                CalibrationPhase.Ready, CalibrationPhase.Saved -> Instructions(state = state, onStart = onStart, onCancel = onCancel)
                CalibrationPhase.LeadIn, is CalibrationPhase.Playing -> Listening(onTap = onTap)
                is CalibrationPhase.Captured -> Captured(state = state, levelDb = phase.levelDb, onPreview = onPreview, onSave = onSave, onRetry = onRetry)
                CalibrationPhase.Exhausted -> Exhausted(onRetry = onRetry, onUseLoudest = onUseLoudest)
            }
        }
    }
}

@Composable
private fun Instructions(state: CalibrationUiState, onStart: () -> Unit, onCancel: () -> Unit) {
    Page {
        Title(stringResource(R.string.calibration_title))
        Body(stringResource(R.string.calibration_step_place))
        Body(stringResource(R.string.calibration_step_volume))
        if (state.streamStep.max > 0) {
            Text(
                text = stringResource(R.string.calibration_volume_now, state.streamStep.current, state.streamStep.max),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("calibration_stream_step"),
            )
        }
        Body(stringResource(R.string.calibration_step_lie_down))
        Body(stringResource(R.string.calibration_step_tap))
        Button(
            onClick = onStart,
            enabled = state.profile != null,
            modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_start"),
        ) {
            Text(stringResource(R.string.calibration_start))
        }
        TextButton(onClick = onCancel, modifier = Modifier.zenMinTouchTarget()) {
            Text(stringResource(R.string.cd_back))
        }
    }
}

/** The whole black surface is the "I hear it" button; the one line of text is barely lit. */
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
            style = MaterialTheme.typography.bodyLarge,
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
) {
    val boost = state.profile?.cueBoostDb ?: AcousticLevels.DEFAULT_BOOST_DB
    val cueDb = AcousticLevels.cueLevelDb(levelDb, boost)
    Page {
        Title(stringResource(R.string.calibration_captured_title))
        Text(
            text = stringResource(R.string.calibration_captured_value, formatDb(levelDb), formatPercent(levelDb)),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("calibration_captured").semantics { liveRegion = LiveRegionMode.Polite },
        )
        Body(stringResource(R.string.calibration_captured_cue, formatDb(cueDb), formatDb(boost, signed = true)))
        OutlinedButton(onClick = onPreview, modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_preview")) {
            Text(stringResource(R.string.calibration_preview))
        }
        Button(onClick = onSave, modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_save")) {
            Text(stringResource(R.string.calibration_save))
        }
        TextButton(onClick = onRetry, modifier = Modifier.zenMinTouchTarget().testTag("calibration_retry")) {
            Text(stringResource(R.string.calibration_retry))
        }
    }
}

@Composable
private fun Exhausted(onRetry: () -> Unit, onUseLoudest: () -> Unit) {
    Page {
        Title(stringResource(R.string.calibration_exhausted_title))
        Body(stringResource(R.string.calibration_exhausted_body))
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("calibration_retry")) {
            Text(stringResource(R.string.calibration_retry))
        }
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
    Text(text = text, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
}

@Composable
private fun Body(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun KeepScreenOnEffect(keepScreenOn: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
}
