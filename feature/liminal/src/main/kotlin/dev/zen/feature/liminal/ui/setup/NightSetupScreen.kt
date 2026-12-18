package dev.zen.feature.liminal.ui.setup

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NightShelter
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.audio.BellCatalog
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.audio.ResonanceDescriptor
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.designsystem.component.GlyphRehearsal
import dev.zen.core.designsystem.component.HoldToConfirmButton
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeHeader
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.PracticeSection
import dev.zen.core.designsystem.component.PracticeStops
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.StatusBadge
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CalibrationFingerprintMatcher
import dev.zen.feature.liminal.domain.CalibrationMatch
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.NightBridgeSelection
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.ReturnAnchorPolicy
import dev.zen.feature.liminal.domain.WristCueMode
import dev.zen.feature.liminal.ui.formatDb
import dev.zen.feature.liminal.ui.night.ReturnWitness
import java.util.Date

@Composable
fun NightSetupRouteScreen(
    viewModel: NightSetupViewModel,
    onBack: () -> Unit,
    onStarted: () -> Unit,
    onOpenProfile: (Long) -> Unit = {},
    onCalibrate: (Long) -> Unit = {},
    onOpenNight: () -> Unit = onStarted,
    embeddedInShell: Boolean = false,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val newProfileName = stringResource(R.string.liminal_new_profile_name)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    // The volume keys fix a stream warning directly: they move the chosen profile's stream here.
    VolumeKeysAdjust(state.profile?.audioOutput)
    // Leaving (a tab, Calibrate) ends a totem preview this screen started; a running night's bells stay.
    DisposableEffect(viewModel) { onDispose { viewModel.stopAudition() } }
    // The silent night notification carries End night; ask once, then start whatever the answer.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.start(onStarted) }
    var pending by remember { mutableStateOf<NightBridgeSelection?>(null) }
    val carryPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pending?.let { viewModel.arm(it, onStarted) }
        pending = null
    }
    // K3: the microphone is asked for only when voice recall is switched on.
    val micPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.onVoiceRecallChanged(true) else viewModel.onMicDenied()
        }
    NightSetupScreen(
        state = state,
        onBack = onBack,
        onModeSelected = viewModel::onModeSelected,
        onContract = viewModel::contract,
        onReturnPolicy = viewModel::onReturnPolicy,
        onGlyphs = viewModel::enableGlyphs,
        onPreviewGlyph = viewModel::previewGlyph,
        onPlacementSelected = viewModel::onPlacementSelected,
        onProfileSelected = viewModel::onProfileSelected,
        onConditioningChanged = viewModel::onConditioningChanged,
        onWristGateChanged = viewModel::onWristGateChanged,
        onVoiceRecallChanged = { enabled ->
            val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (!enabled || granted) viewModel.onVoiceRecallChanged(enabled) else micPermission.launch(Manifest.permission.RECORD_AUDIO)
        },
        onStart = {
            if (state.nightRunning) {
                onOpenNight()
            } else {
                val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                if (granted) viewModel.start(onStarted) else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onTotemSelected = viewModel::onTotemSelected,
        onDraft = viewModel::selectDraft,
        onFloor = { viewModel.calibrate(it, onCalibrate) },
        onCarry = { selection ->
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                viewModel.arm(selection, onStarted)
            } else {
                pending = selection
                carryPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onOpenProfile = onOpenProfile,
        onCalibrate = onCalibrate,
        onNewProfile = { viewModel.createProfile(newProfileName, onOpenProfile) },
        embeddedInShell = embeddedInShell,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    onContract: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    onTotemSelected: (String) -> Unit = {},
    onDraft: (String?) -> Unit = {},
    onReturnPolicy: (ReturnAnchorPolicy) -> Unit = {},
    onGlyphs: (Boolean) -> Unit = {},
    onPreviewGlyph: (PhenomenonTag) -> Unit = {},
    onFloor: (ResonanceDescriptor) -> Unit = {},
    onCarry: (NightBridgeSelection) -> Unit = {},
    onOpenProfile: (Long) -> Unit = {},
    onCalibrate: (Long) -> Unit = {},
    onNewProfile: () -> Unit = {},
    embeddedInShell: Boolean = false,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (!embeddedInShell) {
                PracticeHeader(
                    title = stringResource(R.string.setup_title),
                    backLabel = stringResource(R.string.cd_back),
                    onBack = onBack,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ZenDimens.ScreenPadding, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val choices = state.choices
            val profile = state.profile
            val check = profile?.let { sound ->
                state.options.route?.let { route ->
                    CalibrationFingerprintMatcher.evaluate(
                        sound.calibration,
                        sound,
                        route,
                        state.streamStep?.current ?: 0,
                        choices.placement,
                    )
                }
            }
            val fits = if (profile != null) {
                NightScore(NightSetupViewModel.config(choices, profile, state.micGranted))
            } else {
                true
            }
            OutputContract(choices, onContract)
            if (state.rejected) Text("Sound unavailable. Check Floor Finder and the current route, or select Capture only.")
            state.scheduleNote?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("setup_schedule_note")) }

            if (!state.choices.captureOnly) {
                PracticeSection("Sound check") {
                    if (profile != null) {
                        Text(
                            BellCatalog.displayName(profile.totemSoundId) + " · " + formatDb(profile.cueLevelDb),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val step = state.streamStep?.let { "${it.current} / ${it.max}" } ?: profile.calibratedStreamStep.toString()
                        val stream = if (profile.audioOutput == AudioOutput.ALARM) "Alarm" else "Media"
                        Text(stringResource(R.string.plan_floor, formatDb(profile.whisperFloorDb), stream, step))
                        Text(
                            when (check) {
                                CalibrationMatch.Matched -> "Calibrated · ${state.options.route?.label}"
                                is CalibrationMatch.Mismatch -> check.reason
                                else -> "Put the phone in its overnight position. Calibrate there, then listen from your pillow."
                            },
                        )
                        if (profile.calibration != null && profile.calibratedPlacement != choices.placement) {
                            TextButton({ onPlacementSelected(profile.calibratedPlacement) }) {
                                Text(if (profile.calibratedPlacement == PlacementMode.NIGHTSTAND) "Use nightstand" else "Use mattress")
                            }
                        }
                        if (check == CalibrationMatch.Matched && !state.streamMuted) {
                            var tried by remember(profile, state.streamStep, choices.placement) { mutableStateOf(false) }
                            PracticeButton(
                                "Hear tonight’s chime",
                                {
                                    onTotemSelected(profile.totemSoundId)
                                    tried = true
                                },
                                enabled = !state.nightRunning && !state.starting && !state.busy,
                                modifier = Modifier.fillMaxWidth().testTag("setup_listen"),
                            )
                            if (tried) {
                                Text("Listen from your pillow. Keep the phone volume at the calibrated step.")
                                TextButton({ onOpenProfile(profile.id) }) { Text("Too quiet? Adjust chime level") }
                            }
                        }
                        OutlinedButton({ onCalibrate(profile.id) }, Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.liminal_calibrate_action))
                        }
                    }
                    StreamWarning(state)
                    if (profile == null) TextButton(onNewProfile) { Text("Create a sound profile") }
                }
                PracticeSection(stringResource(R.string.plan_protocol)) {
                    FlowRow(
                        Modifier.fillMaxWidth().selectableGroup(),
                        maxItemsInEachRow = if (isLargeFontScale()) 1 else 2,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LiminalMode.entries.forEach { mode ->
                            val passive = mode == LiminalMode.PASSIVE_TLR
                            val selected = state.choices.mode == mode
                            val colors = MaterialTheme.colorScheme
                            Surface(
                                modifier = Modifier.weight(1f).clip(CircleShape)
                                    .selectable(selected, role = Role.RadioButton) { onModeSelected(mode) }
                                    .testTag(if (passive) "setup_mode_tlr" else "setup_mode_wbtb"),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                color = if (selected) colors.onBackground else colors.background,
                                contentColor = if (selected) colors.background else colors.onBackground,
                            ) {
                                Text(
                                    stringResource(if (passive) R.string.setup_mode_tlr else R.string.setup_mode_wbtb),
                                    Modifier.zenMinTouchTarget().padding(12.dp),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    Text(
                        text =
                        stringResource(
                            if (state.choices.mode == LiminalMode.PASSIVE_TLR) {
                                R.string.setup_mode_tlr_body
                            } else {
                                R.string.setup_mode_wbtb_body
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    val tunedGate = state.choices.silenceGateMinutes
                    if (tunedGate > 0 && state.choices.mode == LiminalMode.PASSIVE_TLR) {
                        Text(
                            text = stringResource(R.string.setup_gate_tuned, tunedGate / 60, tunedGate % 60),
                            style = ZenTheme.typographyTokens.labelMono,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.testTag("setup_gate_tuned"),
                        )
                    }

                    if (state.choices.mode == LiminalMode.WBTB_CANWILD) ReturnOptions(state, onReturnPolicy)
                    SwitchRow(
                        title = stringResource(R.string.setup_conditioning),
                        body = stringResource(R.string.setup_conditioning_body),
                        checked = state.choices.conditioning,
                        onCheckedChange = onConditioningChanged,
                        tag = "setup_conditioning",
                    )
                }
            }
            PracticeSection(stringResource(R.string.setup_placement_heading)) {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceCard(
                        title = stringResource(R.string.setup_placement_mattress),
                        body = stringResource(R.string.setup_placement_mattress_body),
                        selected = state.choices.placement == PlacementMode.MATTRESS_PILLOW,
                        onClick = { onPlacementSelected(PlacementMode.MATTRESS_PILLOW) },
                        tag = "setup_placement_mattress",
                        icon = Icons.Rounded.PhoneAndroid,
                    )
                    ChoiceCard(
                        title = stringResource(R.string.setup_placement_nightstand),
                        body = stringResource(R.string.setup_placement_nightstand_body),
                        selected = state.choices.placement == PlacementMode.NIGHTSTAND,
                        onClick = { onPlacementSelected(PlacementMode.NIGHTSTAND) },
                        tag = "setup_placement_nightstand",
                        icon = Icons.Rounded.NightShelter,
                    )
                }
                if (state.chargingOnBedding) Warning(stringResource(R.string.setup_charging_warning), "setup_charging_warning")
                if (state.lowBattery) Warning(stringResource(R.string.setup_low_battery, state.power.batteryPct), "setup_low_battery")
            }
            if (!choices.captureOnly) {
                PracticeSection(stringResource(R.string.setup_profile_heading)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.profile?.let { profile ->
                            TextButton({ onOpenProfile(profile.id) }) { Text(stringResource(R.string.plan_edit)) }
                        }
                        TextButton(onNewProfile) { Text(stringResource(R.string.plan_new)) }
                    }
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.profiles.forEach { profile ->
                            ProfileRow(
                                profile = profile,
                                selected = profile.id == state.profile?.id,
                                onClick = { onProfileSelected(profile.id) },
                            )
                        }
                    }

                    val activeProfile = state.profile
                    Text(stringResource(R.string.liminal_totems_heading), style = MaterialTheme.typography.titleMedium)
                    if (isLargeFontScale()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BellCatalog.totems.forEach { totem ->
                                TotemChoice(totem.id, totem.displayName, activeProfile?.totemSoundId == totem.id, onTotemSelected, Modifier.fillMaxWidth())
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BellCatalog.totems.forEach { totem ->
                                TotemChoice(totem.id, totem.displayName, activeProfile?.totemSoundId == totem.id, onTotemSelected, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            PracticeSection(stringResource(R.string.plan_capture)) {
                SwitchRow(
                    title = stringResource(R.string.setup_voice_recall),
                    body = stringResource(R.string.setup_voice_recall_body),
                    checked = state.choices.voiceRecall && state.micGranted,
                    onCheckedChange = onVoiceRecallChanged,
                    tag = "setup_voice_recall",
                )
                if (state.voiceNeedsMic) Warning(stringResource(R.string.setup_voice_recall_mic), "setup_voice_recall_mic")

                GlyphRehearsal(state.choices.glyphs, onGlyphs, onPreviewGlyph)
                if (!state.choices.captureOnly) WatchSection(state, onWristGateChanged)
            }
            if (!state.choices.captureOnly && !state.nightRunning && state.profile != null) {
                NightBridgeRow(state, onDraft, onFloor, onCarry, fits)
            }

            PracticeSection(stringResource(R.string.plan_review)) {
                Text(stringResource(R.string.plan_cutoff, choices.cutoffMinute / 60, choices.cutoffMinute % 60))
                if (choices.captureOnly) {
                    Text(stringResource(R.string.plan_silent))
                } else {
                    if (!fits) Text("Move the cutoff later to include a sound window.")
                    if (check != null && check != CalibrationMatch.Matched) {
                        TextButton({ profile?.let { onCalibrate(it.id) } }) { Text("Calibrate before arming") }
                    }
                    if (profile != null) Text(BellCatalog.displayName(profile.totemSoundId) + " · " + formatDb(profile.cueLevelDb))
                    Text(stringResource(R.string.plan_budget, choices.pulses * 3, if (choices.conditioning) 4 else 0))
                    if (choices.mode == LiminalMode.WBTB_CANWILD) {
                        Text(stringResource(R.string.plan_wake))
                        if (!choices.returnPolicy.observe || choices.returnPolicy.nod) Text(stringResource(R.string.plan_nod))
                    }
                }
            }
            Text(
                text = stringResource(R.string.setup_guidance),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.busy) Warning(stringResource(R.string.setup_busy), "setup_busy")
            PracticeButton(
                label = if (choices.captureOnly && !state.nightRunning) {
                    "Start silent night"
                } else if (state.options.draft != null && !state.nightRunning) {
                    "Arm ordinary night without carried tone"
                } else {
                    stringResource(if (state.nightRunning) R.string.liminal_return_night else R.string.liminal_arm_chamber)
                },
                onClick = onStart,
                enabled = state.nightRunning || (
                    state.canStart && fits &&
                        (choices.captureOnly || (!state.streamMuted && (check == null || check == CalibrationMatch.Matched)))
                    ),
                modifier = Modifier.fillMaxWidth().testTag("setup_start"),
            )
        }
    }
}

@Composable
private fun TotemChoice(
    id: String,
    name: String,
    selected: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sub =
        when (id) {
            "totem_theta_shimmer" -> stringResource(R.string.liminal_totem_theta_sub)
            "totem_crystal_drop" -> stringResource(R.string.liminal_totem_crystal_sub)
            else -> stringResource(R.string.liminal_totem_bowl_sub)
        }
    val icon =
        when (id) {
            "totem_theta_shimmer" -> Icons.Rounded.Waves
            "totem_crystal_drop" -> Icons.Rounded.WaterDrop
            else -> Icons.Rounded.RadioButtonChecked
        }
    TotemTile(title = name, subtitle = sub, icon = icon, selected = selected, onClick = { onSelect(id) }, modifier = modifier)
}

@Composable
private fun TotemTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val accent = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    Surface(
        modifier = modifier.zenMinTouchTarget().clip(shape).selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else ZenTheme.colors.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = ZenTheme.typographyTokens.labelMono,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WatchSection(
    state: NightSetupUiState,
    onWristGateChanged: (Boolean) -> Unit,
) {
    RecessedWell(contentPadding = PaddingValues(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Watch,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.setup_watch_heading),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (!state.watchTransportAvailable) {
                StatusBadge(
                    text = stringResource(R.string.liminal_watch_blocked_badge),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f),
                    contentColor = MaterialTheme.colorScheme.secondary,
                )
            } else {
                state.watchReachable?.let { reachable ->
                    StatusBadge(
                        text = stringResource(if (reachable) R.string.liminal_watch_paired_badge else R.string.liminal_watch_standby_badge),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (reachable) 0.7f else 0.3f),
                        contentColor = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
        if (!state.watchTransportAvailable) {
            Text(
                text = stringResource(R.string.setup_watch_strict_offline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("setup_watch_status"),
            )
        } else {
            state.watchReachable?.let { reachable ->
                Text(
                    text = stringResource(if (reachable) R.string.setup_watch_connected else R.string.setup_watch_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("setup_watch_status"),
                )
            }
        }
        SwitchRow(
            title = stringResource(R.string.setup_wrist_gate),
            body = stringResource(R.string.setup_wrist_gate_body),
            checked = state.choices.wristGate,
            onCheckedChange = onWristGateChanged,
            tag = "setup_wrist_gate",
        )
        if (state.choices.wristGate || state.choices.wristCue != WristCueMode.OFF) {
            Text(
                text = stringResource(R.string.setup_watch_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("setup_watch_tip"),
            )
        }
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
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ChoiceCard(
    title: String,
    body: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier =
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag(tag),
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else ZenTheme.colors.cardBorder),
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RadioButton(selected = selected, onClick = null)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                }
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ProfileRow(profile: AcousticProfile, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag("setup_profile_${profile.id}"),
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else ZenTheme.colors.recessedWell,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else ZenTheme.colors.cardBorder.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RadioButton(selected = selected, onClick = null)
            Column(modifier = Modifier.weight(1f)) {
                Text(profile.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    stringResource(R.string.setup_profile_detail, BellCatalog.displayName(profile.totemSoundId), formatDb(profile.cueLevelDb)),
                    style = ZenTheme.typographyTokens.labelMono,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
    RecessedWell(
        borderColor = ZenTheme.colors.amberWarning.copy(alpha = 0.65f),
        contentPadding = PaddingValues(10.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = ZenTheme.colors.amberWarning,
            modifier = Modifier.testTag(tag).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun NightBridgeRow(
    state: NightSetupUiState,
    onDraft: (String?) -> Unit,
    onFloor: (ResonanceDescriptor) -> Unit,
    onCarry: (NightBridgeSelection) -> Unit,
    fits: Boolean,
) {
    val time = android.text.format.DateFormat.getTimeFormat(LocalContext.current)
    val draft = state.options.draft
    var expanded by remember { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Close Night bridge" else "Night bridge · Floor Finder") }
    if (expanded) {
        Text("Calibrate a strike-free bowl on the selected stream and placement.")
        Row {
            ResonanceCatalog.bowls.forEach { bowl ->
                TextButton(onClick = { onFloor(bowl) }) { Text(ResonanceCatalog.pitch(bowl)) }
            }
        }
        state.options.tones.forEach { sit ->
            val bowl = ResonanceCatalog.decode(sit.link.descriptorJson) ?: return@forEach
            val suffix = if (sit.outcome == "COMPLETED") "" else " · interrupted"
            TextButton(onClick = { onDraft(sit.link.id) }) {
                Text("Select ${ResonanceCatalog.pitch(bowl)} · ${time.format(Date(sit.startedAt))} sit$suffix")
            }
        }
    }
    if (state.rejected) Text("Tone unavailable. Check the sit, route and Floor Finder before arming again.")
    if (draft == null) return
    val bowl = ResonanceCatalog.decode(draft.link.descriptorJson) ?: return
    val pitch = ResonanceCatalog.pitch(bowl)
    val selection = state.selection
    Text("Night contract · Strike-free $pitch from ${time.format(Date(draft.startedAt))} sit")
    Text("Timing and cue count stay the same. This tone replaces Ghost Chimes and any selected conditioning.")

    if (selection == null) {
        TextButton(onClick = { onFloor(bowl) }) { Text("Calibrate strike-free $pitch in Floor Finder") }
    } else {
        val floor = selection.calibration
        Text("${floor.routeLabel} · ${floor.audioOutputName} step ${floor.streamStep} · floor ${formatDb(selection.floorDb)}")
    }
    HoldToConfirmButton(
        label = "Hold 1.5 s to arm with $pitch",
        enabled = fits && state.canStart && selection != null,
        onConfirm = { selection?.let(onCarry) },
        modifier = Modifier.fillMaxWidth(),
    )
    TextButton(onClick = { onDraft(null) }) { Text("Not tonight") }
}

@Composable
private fun ReturnOptions(state: NightSetupUiState, change: (ReturnAnchorPolicy) -> Unit) {
    val policy = state.choices.returnPolicy
    var rehearse by remember { mutableStateOf(false) }
    var practiced by remember { mutableStateOf(false) }
    Text("Return anchor", style = MaterialTheme.typography.titleMedium)
    SwitchRow(
        "Observe quiet · experimental",
        if (policy.observe) "Quiet describes movement only. Sleep may begin earlier or later." else "Preset bridge · use the existing eight-minute timer.",
        policy.observe,
        { change(policy.copy(observe = it)) },
        "observe_quiet",
    )
    if (!policy.observe) return
    Text("After the wake tap, hold to reveal return options. Otherwise observation starts at bridge end. Up to two 3-minute checks within 15 minutes of bridge end. Cues follow the end of observed quiet by 20, 35 and 50 minutes.")
    if (state.choices.placement == PlacementMode.NIGHTSTAND) {
        Text("A still nightstand gives no body-motion evidence. Use a manual timer or the uncertainty choice below unless a qualified watch supplies evidence.")
    } else {
        Text("A partner or pet can move the mattress. Keep a charging or hot phone off bedding and away from your body.")
        if (!state.phoneEvidenceAvailable) Text("Mattress sensing unavailable. Choose nightstand or a manual timer.")
    }
    if (state.choices.placement == PlacementMode.NIGHTSTAND && (!state.watchTransportAvailable || state.watchReachable != true || !policy.useWrist)) {
        Text("No motion source selected. Use the manual timer or the fallback below.")
    }
    if (state.watchTransportAvailable && state.watchReachable == true) {
        SwitchRow(
            "Include wrist evidence",
            "Requires an armed, worn watch with passive heart rate access. An awake baseline is optional.",
            policy.useWrist,
            { change(policy.copy(useWrist = it)) },
            "return_wrist",
        )
    }
    SwitchRow(
        "If uncertain, use preset bridge",
        if (policy.fallbackToPreset) "Use the original bridge timer if evidence is missing." else "Skip rebound cues if evidence is missing.",
        policy.fallbackToPreset,
        { change(policy.copy(fallbackToPreset = it)) },
        "return_preset_fallback",
    )
    SwitchRow(
        "Nod chime",
        "Play at bridge end unless you start observation earlier.",
        policy.nod,
        { change(policy.copy(nod = it)) },
        "return_nod",
    )
    SwitchRow(
        "Touch witness",
        "Rest a finger for at least two seconds, then let go comfortably. A release marks an action only.",
        policy.witness,
        { change(policy.copy(witness = it)) },
        "return_witness",
    )
    if (policy.witness) {
        TextButton(onClick = { rehearse = true }) { Text("Rehearse release") }
        if (rehearse) {
            ReturnWitness { accepted ->
                practiced = accepted
                rehearse = false
            }
        }
        if (practiced) Text("Release recognized. Nothing was scheduled.")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OutputContract(choices: NightChoices, change: (Boolean, Int, Int) -> Unit) {
    val silent = choices.captureOnly
    val count = choices.pulses
    val cutoff = choices.cutoffMinute
    var explain by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.plan_sound), style = PracticeHeading)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PracticeStops(
                labels = listOf(R.string.plan_chimes, R.string.plan_capture_only),
                tags = listOf("contract_sound", "contract_capture"),
                selected = if (silent) 1 else 0,
            ) { change(it == 1, count, cutoff) }
        }
        if (!silent) {
            Text(stringResource(R.string.plan_pulses))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PracticeStops(
                    labels = listOf(R.string.plan_one, R.string.plan_two, R.string.plan_three),
                    tags = (1..3).map { "contract_pulses_$it" },
                    selected = count - 1,
                ) { change(false, it + 1, cutoff) }
            }
            Text("Up to ${3 * count} chimes across three windows")
        }
        var editing by remember { mutableStateOf(false) }
        if (editing) {
            val time = androidx.compose.material3.rememberTimePickerState(cutoff / 60, cutoff % 60, true)
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { editing = false },
                title = { Text(stringResource(R.string.plan_time), style = PracticeHeading) },
                text = { androidx.compose.material3.TimeInput(time) },
                confirmButton = {
                    TextButton({
                        change(silent, count, time.hour * 60 + time.minute)
                        editing = false
                    }) { Text(stringResource(android.R.string.ok)) }
                },
                dismissButton = { TextButton({ editing = false }) { Text(stringResource(android.R.string.cancel)) } },
            )
        }
        TextButton(onClick = { editing = true }) {
            Text("Morning cutoff · %02d:%02d".format(cutoff / 60, cutoff % 60))
        }
        TextButton(onClick = { explain = !explain }) { Text("Explain tonight’s outputs") }
        if (explain) Text("A bookmark or finished memo protects 12 minutes of quiet. Hold one finger for 0.9 seconds to reveal Quiet until morning. Skipped cues never replay. Alarm policies may suppress this. External alarms remain separate.")
    }
}
