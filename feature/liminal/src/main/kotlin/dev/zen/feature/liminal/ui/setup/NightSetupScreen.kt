package dev.zen.feature.liminal.ui.setup

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.audio.BellCatalog
import dev.zen.core.common.AudioOutput
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.WristCueMode
import dev.zen.feature.liminal.ui.formatDb
import java.util.Date

@Composable
fun NightSetupRouteScreen(
    viewModel: NightSetupViewModel,
    onBack: () -> Unit,
    onStarted: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    // The volume keys fix a stream warning directly: they move the chosen profile's stream here.
    VolumeKeysAdjust(state.profile?.audioOutput)
    // The silent night notification carries End night; ask once, then start whatever the answer.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.start(onStarted) }
    // K3: the microphone is asked for only when voice recall is switched on.
    val micPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.onVoiceRecallChanged(true) else viewModel.onMicDenied()
        }
    NightSetupScreen(
        state = state,
        onBack = onBack,
        onModeSelected = viewModel::onModeSelected,
        onPlacementSelected = viewModel::onPlacementSelected,
        onProfileSelected = viewModel::onProfileSelected,
        onConditioningChanged = viewModel::onConditioningChanged,
        onWristGateChanged = viewModel::onWristGateChanged,
        onWristCueSelected = viewModel::onWristCueSelected,
        onVoiceRecallChanged = { enabled ->
            val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (!enabled || granted) viewModel.onVoiceRecallChanged(enabled) else micPermission.launch(Manifest.permission.RECORD_AUDIO)
        },
        onStart = {
            val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (granted) viewModel.start(onStarted) else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NightSetupScreen(
    state: NightSetupUiState,
    onBack: () -> Unit,
    onModeSelected: (LiminalMode) -> Unit,
    onPlacementSelected: (PlacementMode) -> Unit,
    onProfileSelected: (Long) -> Unit,
    onConditioningChanged: (Boolean) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    onVoiceRecallChanged: (Boolean) -> Unit = {},
    onWristGateChanged: (Boolean) -> Unit = {},
    onWristCueSelected: (WristCueMode) -> Unit = {},
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.setup_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.zenMinTouchTarget()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ZenDimens.ScreenPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Heading(stringResource(R.string.setup_protocol_heading))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceCard(
                    title = stringResource(R.string.setup_mode_tlr),
                    body = stringResource(R.string.setup_mode_tlr_body),
                    selected = state.choices.mode == LiminalMode.PASSIVE_TLR,
                    onClick = { onModeSelected(LiminalMode.PASSIVE_TLR) },
                    tag = "setup_mode_tlr",
                )
                ChoiceCard(
                    title = stringResource(R.string.setup_mode_wbtb),
                    body = stringResource(R.string.setup_mode_wbtb_body),
                    selected = state.choices.mode == LiminalMode.WBTB_CANWILD,
                    onClick = { onModeSelected(LiminalMode.WBTB_CANWILD) },
                    tag = "setup_mode_wbtb",
                )
            }

            Heading(stringResource(R.string.setup_placement_heading))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceCard(
                    title = stringResource(R.string.setup_placement_mattress),
                    body = stringResource(R.string.setup_placement_mattress_body),
                    selected = state.choices.placement == PlacementMode.MATTRESS_PILLOW,
                    onClick = { onPlacementSelected(PlacementMode.MATTRESS_PILLOW) },
                    tag = "setup_placement_mattress",
                )
                ChoiceCard(
                    title = stringResource(R.string.setup_placement_nightstand),
                    body = stringResource(R.string.setup_placement_nightstand_body),
                    selected = state.choices.placement == PlacementMode.NIGHTSTAND,
                    onClick = { onPlacementSelected(PlacementMode.NIGHTSTAND) },
                    tag = "setup_placement_nightstand",
                )
            }
            if (state.chargingOnBedding) Warning(stringResource(R.string.setup_charging_warning), "setup_charging_warning")
            if (state.lowBattery) Warning(stringResource(R.string.setup_low_battery, state.power.batteryPct), "setup_low_battery")

            Heading(stringResource(R.string.setup_profile_heading))
            Column(Modifier.selectableGroup()) {
                state.profiles.forEach { profile ->
                    ProfileRow(profile = profile, selected = profile.id == state.profile?.id, onClick = { onProfileSelected(profile.id) })
                }
            }
            StreamWarning(state)

            SwitchRow(
                title = stringResource(R.string.setup_conditioning),
                body = stringResource(R.string.setup_conditioning_body),
                checked = state.choices.conditioning,
                onCheckedChange = onConditioningChanged,
                tag = "setup_conditioning",
            )
            SwitchRow(
                title = stringResource(R.string.setup_voice_recall),
                body = stringResource(R.string.setup_voice_recall_body),
                checked = state.choices.voiceRecall && state.micGranted,
                onCheckedChange = onVoiceRecallChanged,
                tag = "setup_voice_recall",
            )
            if (state.voiceNeedsMic) Warning(stringResource(R.string.setup_voice_recall_mic), "setup_voice_recall_mic")

            WatchSection(state, onWristGateChanged, onWristCueSelected)

            state.preview?.let { PlanPreview(it, state.choices.mode) }
            val tunedGate = state.choices.silenceGateMinutes
            if (tunedGate > 0 && state.choices.mode == LiminalMode.PASSIVE_TLR) {
                Text(
                    text = stringResource(R.string.setup_gate_tuned, tunedGate / 60, tunedGate % 60),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("setup_gate_tuned"),
                )
            }
            Text(
                text = stringResource(R.string.setup_guidance),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.busy) Warning(stringResource(R.string.setup_busy), "setup_busy")
            Button(
                onClick = onStart,
                enabled = state.canStart,
                modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("setup_start"),
            ) {
                Text(stringResource(R.string.setup_start))
            }
        }
    }
}

/** K5: the optional Pixel Watch. Everything here falls back to the phone when the watch is missing. */
@Composable
private fun WatchSection(
    state: NightSetupUiState,
    onWristGateChanged: (Boolean) -> Unit,
    onWristCueSelected: (WristCueMode) -> Unit,
) {
    Heading(stringResource(R.string.setup_watch_heading))
    state.watchReachable?.let { reachable ->
        Text(
            text = stringResource(if (reachable) R.string.setup_watch_connected else R.string.setup_watch_missing),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("setup_watch_status"),
        )
    }
    SwitchRow(
        title = stringResource(R.string.setup_wrist_gate),
        body = stringResource(R.string.setup_wrist_gate_body),
        checked = state.choices.wristGate,
        onCheckedChange = onWristGateChanged,
        tag = "setup_wrist_gate",
    )
    Text(stringResource(R.string.setup_wrist_cue_heading), style = MaterialTheme.typography.titleSmall)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(WristCueMode.OFF, R.string.setup_wrist_cue_off, R.string.setup_wrist_cue_off_body),
            Triple(WristCueMode.WITH_CHIME, R.string.setup_wrist_cue_with, R.string.setup_wrist_cue_with_body),
            Triple(WristCueMode.WRIST_ONLY, R.string.setup_wrist_cue_only, R.string.setup_wrist_cue_only_body),
        ).forEach { (mode, title, body) ->
            ChoiceCard(
                title = stringResource(title),
                body = stringResource(body),
                selected = state.choices.wristCue == mode,
                onClick = { onWristCueSelected(mode) },
                tag = "setup_wrist_cue_${mode.name.lowercase()}",
            )
        }
    }
    if (state.choices.wristCue != WristCueMode.OFF) {
        Text(
            text = stringResource(R.string.setup_wrist_alarm_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("setup_wrist_alarm_note"),
        )
    }
    if (state.choices.wristGate || state.choices.wristCue != WristCueMode.OFF) {
        Text(
            text = stringResource(R.string.setup_watch_tip),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("setup_watch_tip"),
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    body: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun Heading(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun ChoiceCard(
    title: String,
    body: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    Card(
        modifier =
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag(tag),
        colors =
        CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RadioButton(selected = selected, onClick = null)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ProfileRow(profile: AcousticProfile, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag("setup_profile_${profile.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column {
            Text(profile.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.setup_profile_detail, BellCatalog.displayName(profile.totemSoundId), formatDb(profile.cueLevelDb)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Plan 0002 §3.2: the chosen profile's stream is off, or not at the step its floor was measured at. */
@Composable
private fun StreamWarning(state: NightSetupUiState) {
    val profile = state.profile ?: return
    val step = state.streamStep ?: return
    val stream =
        stringResource(
            when (profile.audioOutput) {
                AudioOutput.ALARM -> R.string.profile_output_alarm
                AudioOutput.MEDIA -> R.string.profile_output_media
            },
        )
    when {
        state.streamMuted -> Warning(stringResource(R.string.setup_stream_muted, stream, profile.calibratedStreamStep), "setup_stream_muted")

        state.streamChangedSinceCalibration ->
            Warning(stringResource(R.string.profile_stream_changed, step.current, step.max, profile.calibratedStreamStep), "setup_stream_changed")
    }
}

@Composable
private fun Warning(text: String, tag: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = ZenTheme.colors.amberWarning,
        modifier = Modifier.testTag(tag).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun PlanPreview(preview: NightPlanPreview, mode: LiminalMode) {
    val context = LocalContext.current
    val format = remember(context) { DateFormat.getTimeFormat(context) }
    val cues = preview.cueWalls.joinToString(", ") { format.format(Date(it)) }
    val lightsOut = format.format(Date(preview.lightsOutWall))
    Text(
        text =
        stringResource(
            if (mode == LiminalMode.PASSIVE_TLR) R.string.setup_preview_tlr else R.string.setup_preview_wbtb,
            lightsOut,
            cues,
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.testTag("setup_preview"),
    )
}
