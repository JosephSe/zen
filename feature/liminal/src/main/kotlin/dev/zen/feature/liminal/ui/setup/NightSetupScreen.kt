package dev.zen.feature.liminal.ui.setup

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.NightShelter
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.ShieldMoon
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.InstrumentPrimaryButton
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.SectionEyebrow
import dev.zen.core.designsystem.component.SegmentedInstrumentBar
import dev.zen.core.designsystem.component.StatusBadge
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.AcousticProfile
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
        onReturnPolicy = viewModel::onReturnPolicy,
        onGlyphs = viewModel::enableGlyphs,
        onPreviewGlyph = viewModel::previewGlyph,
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
                TopAppBar(
                    title = { Text(stringResource(R.string.setup_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.zenMinTouchTarget()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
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
            // Lab status eyebrow
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionEyebrow(
                    label = stringResource(R.string.liminal_lab_eyebrow),
                    dotColor = MaterialTheme.colorScheme.secondary,
                    labelColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                StatusBadge(
                    text = stringResource(R.string.liminal_veil_ready),
                    contentColor = MaterialTheme.colorScheme.primary,
                )
            }

            // Card 1: Liminal Gateway Matrix (Protocol + Acoustic Totems)
            InstrumentCard(borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.liminal_protocol_engine),
                            style = ZenTheme.typographyTokens.labelStatus,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Text(
                            text = stringResource(R.string.liminal_gateway_matrix),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                SegmentedInstrumentBar(
                    options = LiminalMode.entries,
                    selected = state.choices.mode,
                    onSelect = onModeSelected,
                    accentColor = MaterialTheme.colorScheme.primary,
                    label = { mode ->
                        when (mode) {
                            LiminalMode.PASSIVE_TLR -> stringResource(R.string.setup_mode_tlr).uppercase()
                            LiminalMode.WBTB_CANWILD -> stringResource(R.string.setup_mode_wbtb).uppercase()
                        }
                    },
                    subtitle = { mode ->
                        when (mode) {
                            LiminalMode.PASSIVE_TLR -> stringResource(R.string.liminal_tlr_sub)
                            LiminalMode.WBTB_CANWILD -> stringResource(R.string.liminal_wbtb_sub)
                        }
                    },
                    optionModifier = { mode ->
                        Modifier.testTag(if (mode == LiminalMode.PASSIVE_TLR) "setup_mode_tlr" else "setup_mode_wbtb")
                    },
                )

                if (state.choices.mode == LiminalMode.WBTB_CANWILD) ReturnOptions(state, onReturnPolicy)
                // Acoustic Totems 3-column selector
                val activeProfile = state.profile
                RecessedWell(contentPadding = PaddingValues(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.liminal_totems_heading),
                            style = ZenTheme.typographyTokens.labelMono,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        StatusBadge(
                            text = stringResource(R.string.liminal_totems_cached),
                            contentColor = MaterialTheme.colorScheme.primary,
                        )
                    }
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

                state.preview?.let { PlanPreview(it, state.choices.mode) }
                val tunedGate = state.choices.silenceGateMinutes
                if (tunedGate > 0 && state.choices.mode == LiminalMode.PASSIVE_TLR) {
                    Text(
                        text = stringResource(R.string.setup_gate_tuned, tunedGate / 60, tunedGate % 60),
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.testTag("setup_gate_tuned"),
                    )
                }
            }

            // Card 2: Whisper-Floor Calibrator & Acoustic Profile Selector
            InstrumentCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.liminal_profiler_eyebrow),
                            style = ZenTheme.typographyTokens.labelStatus,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Text(
                            text = stringResource(R.string.liminal_calibrator_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    state.profile?.let { prof ->
                        Surface(
                            onClick = { onCalibrate(prof.id) },
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            modifier = Modifier.zenMinTouchTarget(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Hearing,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.liminal_calibrate_action),
                                    style = ZenTheme.typographyTokens.labelMono,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                // Active profile numeric telemetry + Ghost Chime Escalation Ladder
                state.profile?.let { prof ->
                    RecessedWell(contentPadding = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.liminal_current_floor_label),
                                    style = ZenTheme.typographyTokens.labelStatus,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                                Text(
                                    text = formatDb(prof.whisperFloorDb),
                                    style = ZenTheme.typographyTokens.timerMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val streamLabel = if (prof.audioOutput == AudioOutput.ALARM) "ALARM" else "MEDIA"
                                Text(
                                    text = stringResource(R.string.liminal_gain_label, streamLabel),
                                    style = ZenTheme.typographyTokens.labelStatus,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                                val stepText =
                                    state.streamStep?.let { "${String.format("%02d", it.current)} / ${it.max}" }
                                        ?: "STEP ${prof.calibratedStreamStep}"
                                Text(
                                    text = stepText,
                                    style = ZenTheme.typographyTokens.cadenceMetric,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Text(
                                    text = stringResource(R.string.liminal_sub_arousal_locked),
                                    style = ZenTheme.typographyTokens.labelMono,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    // 4-tier Ghost Chime Escalation Ladder
                    SectionEyebrow(
                        label = stringResource(R.string.liminal_ladder_heading),
                        trailing = stringResource(R.string.liminal_ladder_cap),
                        trailingColor = MaterialTheme.colorScheme.secondary,
                    )
                    val base = prof.cueLevelDb
                    val tiers =
                        listOf(
                            LadderTier("PULSE 1", "Base", formatDb(base), highlightPrimary = true),
                            LadderTier("PULSE 2", "+1.5 dB", formatDb((base + 1.5f).coerceIn(-54f, 0f))),
                            LadderTier("PULSE 3", "+3.0 dB", formatDb((base + 3f).coerceIn(-54f, 0f)), highlightSecondary = true),
                            LadderTier("1-TAP", "Bookmark", "Stops", dimmed = true),
                        )
                    if (isLargeFontScale()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            tiers.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    pair.forEach { t ->
                                        LadderTierCell(t.tier, t.delta, t.level, t.highlightPrimary, Modifier.weight(1f), t.highlightSecondary, t.dimmed)
                                    }
                                }
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            tiers.forEach { t ->
                                LadderTierCell(t.tier, t.delta, t.level, t.highlightPrimary, Modifier.weight(1f), t.highlightSecondary, t.dimmed)
                            }
                        }
                    }
                }

                // Profile selector & management
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.setup_profile_heading).uppercase(),
                        style = ZenTheme.typographyTokens.labelStatus,
                        color = MaterialTheme.colorScheme.outline,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.profile?.let { prof ->
                            CompactProfileChip(
                                icon = Icons.Rounded.Edit,
                                label = "EDIT",
                                onClick = { onOpenProfile(prof.id) },
                            )
                        }
                        CompactProfileChip(
                            icon = Icons.Rounded.Add,
                            label = "NEW",
                            onClick = onNewProfile,
                        )
                    }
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
                StreamWarning(state)
            }

            // Card 3: Sensor Gates & Anchors
            InstrumentCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.liminal_sensor_gates_heading),
                        style = ZenTheme.typographyTokens.labelStatus,
                        color = MaterialTheme.colorScheme.outline,
                    )
                    Icon(
                        imageVector = Icons.Rounded.Sensors,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }

                // Bedtime Conditioning
                RecessedWell(contentPadding = PaddingValues(12.dp)) {
                    SwitchRow(
                        title = stringResource(R.string.setup_conditioning),
                        body = stringResource(R.string.setup_conditioning_body),
                        checked = state.choices.conditioning,
                        onCheckedChange = onConditioningChanged,
                        tag = "setup_conditioning",
                    )
                }

                // Phone Placement & Mattress Stillness Gate
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.setup_placement_heading).uppercase(),
                        style = ZenTheme.typographyTokens.labelStatus,
                        color = MaterialTheme.colorScheme.outline,
                    )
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

                // Pixel Watch Wrist REM Gate
                WatchSection(state, onWristGateChanged, onWristCueSelected)

                GlyphRehearsal(state.choices.glyphs, onGlyphs, onPreviewGlyph)

                // 2-Finger Voice Recall
                RecessedWell(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            StatusBadge(
                                text = stringResource(R.string.liminal_voice_private_badge),
                                contentColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    SwitchRow(
                        title = stringResource(R.string.setup_voice_recall),
                        body = stringResource(R.string.setup_voice_recall_body),
                        checked = state.choices.voiceRecall && state.micGranted,
                        onCheckedChange = onVoiceRecallChanged,
                        tag = "setup_voice_recall",
                    )
                    if (state.voiceNeedsMic) Warning(stringResource(R.string.setup_voice_recall_mic), "setup_voice_recall_mic")
                }
            }

            if (!state.nightRunning && state.profile != null) {
                NightBridgeRow(state, onDraft, onFloor, onCarry)
            }
            // Zero-photon note & Arm Night Chamber CTA
            Text(
                text = stringResource(R.string.liminal_zero_photon_footer),
                style = ZenTheme.typographyTokens.labelStatus,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.setup_guidance),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.busy) Warning(stringResource(R.string.setup_busy), "setup_busy")
            InstrumentPrimaryButton(
                text = if (state.options.draft != null && !state.nightRunning) {
                    "Arm ordinary night without carried tone"
                } else {
                    stringResource(if (state.nightRunning) R.string.liminal_return_night else R.string.liminal_arm_chamber)
                },
                icon = Icons.Rounded.ShieldMoon,
                onClick = onStart,
                enabled = state.canStart || state.nightRunning,
                modifier = Modifier.fillMaxWidth().testTag("setup_start"),
            )
            Text(
                text = stringResource(R.string.liminal_veil_dissolve_note),
                style = ZenTheme.typographyTokens.labelMono,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }
    }
}

private data class LadderTier(
    val tier: String,
    val delta: String,
    val level: String,
    val highlightPrimary: Boolean = false,
    val highlightSecondary: Boolean = false,
    val dimmed: Boolean = false,
)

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
    val shape = RoundedCornerShape(6.dp)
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
private fun LadderTierCell(
    tier: String,
    delta: String,
    level: String,
    highlightPrimary: Boolean,
    modifier: Modifier = Modifier,
    highlightSecondary: Boolean = false,
    dimmed: Boolean = false,
) {
    val shape = RoundedCornerShape(6.dp)
    val levelColor =
        when {
            highlightPrimary -> MaterialTheme.colorScheme.primary
            highlightSecondary -> MaterialTheme.colorScheme.secondary
            dimmed -> MaterialTheme.colorScheme.outline
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (dimmed) ZenTheme.colors.recessedWell else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, if (highlightPrimary) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else ZenTheme.colors.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(tier, style = ZenTheme.typographyTokens.labelStatus, color = MaterialTheme.colorScheme.outline, maxLines = 1)
            Text(delta, style = ZenTheme.typographyTokens.labelMono, color = levelColor, maxLines = 1)
            Text(level, style = ZenTheme.typographyTokens.labelMono, color = levelColor, maxLines = 1)
        }
    }
}

@Composable
private fun CompactProfileChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.zenMinTouchTarget(),
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, ZenTheme.colors.cardBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
            Text(label, style = ZenTheme.typographyTokens.labelMono, color = MaterialTheme.colorScheme.onSurface)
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
        Text(
            text = stringResource(R.string.setup_wrist_cue_heading).uppercase(),
            style = ZenTheme.typographyTokens.labelStatus,
            color = MaterialTheme.colorScheme.outline,
        )
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("setup_wrist_alarm_note"),
            )
        }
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
    val shape = RoundedCornerShape(8.dp)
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
    val shape = RoundedCornerShape(8.dp)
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
private fun PlanPreview(preview: NightPlanPreview, mode: LiminalMode) {
    val context = LocalContext.current
    val format = remember(context) { DateFormat.getTimeFormat(context) }
    val cues = preview.cueWalls.joinToString(", ") { format.format(Date(it)) }
    val lightsOut = format.format(Date(preview.lightsOutWall))
    RecessedWell(
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        contentPadding = PaddingValues(10.dp),
    ) {
        Text(
            text =
            stringResource(
                if (mode == LiminalMode.PASSIVE_TLR) R.string.setup_preview_tlr else R.string.setup_preview_wbtb,
                lightsOut,
                cues,
            ),
            style = ZenTheme.typographyTokens.labelMono,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("setup_preview"),
        )
    }
}

@Composable
private fun NightBridgeRow(
    state: NightSetupUiState,
    onDraft: (String?) -> Unit,
    onFloor: (ResonanceDescriptor) -> Unit,
    onCarry: (NightBridgeSelection) -> Unit,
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
    if (state.choices.wristCue == WristCueMode.WRIST_ONLY) Text("Wrist only · no sound fallback for Ghost Chimes.")
    if (selection == null) {
        TextButton(onClick = { onFloor(bowl) }) { Text("Calibrate strike-free $pitch in Floor Finder") }
    } else {
        val floor = selection.calibration
        Text("${floor.routeLabel} · ${floor.audioOutputName} step ${floor.streamStep} · floor ${formatDb(selection.floorDb)}")
    }
    HoldToConfirmButton(
        label = "Hold 1.5 s to arm with $pitch",
        enabled = state.canStart && selection != null,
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
