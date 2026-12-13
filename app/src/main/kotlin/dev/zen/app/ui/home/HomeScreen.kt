package dev.zen.app.ui.home

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.app.R
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.DurationFormatter
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.InstrumentGhostButton
import dev.zen.core.designsystem.component.InstrumentIconSquare
import dev.zen.core.designsystem.component.InstrumentPrimaryButton
import dev.zen.core.designsystem.component.InstrumentProgressRail
import dev.zen.core.designsystem.component.InstrumentSecondaryButton
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.SectionEyebrow
import dev.zen.core.designsystem.component.SegmentedInstrumentBar
import dev.zen.core.designsystem.component.StatusBadge
import dev.zen.core.designsystem.component.TelemetryRow
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun HomeRouteScreen(
    viewModel: HomeViewModel,
    featureEntries: Set<FeatureEntry>,
    onFeatureClick: (FeatureEntry) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit = { _, _ -> },
    onOpenSequenceEditor: (SequenceId) -> Unit = {},
    onOpenLiminalTab: () -> Unit = {},
    onOpenSadhanaTab: () -> Unit = {},
    onOpenCalibration: (Long) -> Unit = {},
    embeddedInShell: Boolean = false,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sortedEntries = remember(featureEntries) { featureEntries.sortedBy { it.order } }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshDiagnostics()
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.stopTotemPreview() }
    }

    HomeHubScreen(
        uiState = uiState,
        featureEntries = sortedEntries,
        onFeatureClick = onFeatureClick,
        onReturnToActiveSession = onReturnToActiveSession,
        onOpenSettings = onOpenSettings,
        onStartSequence = onStartSequence,
        onOpenSequenceEditor = onOpenSequenceEditor,
        onOpenLiminalTab = onOpenLiminalTab,
        onOpenSadhanaTab = onOpenSadhanaTab,
        onOpenCalibration = onOpenCalibration,
        onPreviewTotem = viewModel::previewTotem,
        embeddedInShell = embeddedInShell,
        modifier = modifier,
    )
}

/** Legacy entry point preserved for existing standalone HomeScreen unit tests. */
@Composable
fun HomeScreen(
    featureEntries: List<FeatureEntry>,
    activePractice: ActivePracticeType,
    onFeatureClick: (FeatureEntry) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeHubScreen(
        uiState = HomeUiState(activePractice = activePractice),
        featureEntries = featureEntries,
        onFeatureClick = onFeatureClick,
        onReturnToActiveSession = onReturnToActiveSession,
        onOpenSettings = onOpenSettings,
        onStartSequence = { _, _ -> },
        onOpenSequenceEditor = {},
        onOpenLiminalTab = {},
        onOpenSadhanaTab = {},
        onOpenCalibration = {},
        onPreviewTotem = {},
        embeddedInShell = false,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeHubScreen(
    uiState: HomeUiState,
    featureEntries: List<FeatureEntry>,
    onFeatureClick: (FeatureEntry) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit,
    onOpenSequenceEditor: (SequenceId) -> Unit,
    onOpenLiminalTab: () -> Unit,
    onOpenSadhanaTab: () -> Unit,
    onOpenCalibration: (Long) -> Unit,
    onPreviewTotem: () -> Unit,
    embeddedInShell: Boolean,
    modifier: Modifier = Modifier,
) {
    val sortedEntries = remember(featureEntries) { featureEntries.sortedBy { it.order } }
    var selectedDepth by rememberSaveable { mutableStateOf(SadhanaDepth.DAILY) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (!embeddedInShell) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.home_title),
                                style = MaterialTheme.typography.headlineMedium,
                            )
                            Text(
                                text = stringResource(R.string.home_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.zenMinTouchTarget().testTag("home_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.cd_open_settings),
                            )
                        }
                    },
                    colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding =
            PaddingValues(
                horizontal = ZenDimens.ScreenPadding,
                vertical = 14.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. System Diagnostic Sub-Bar
            if (uiState.reliability != null || embeddedInShell) {
                item(key = "diagnostic_bar") {
                    SystemDiagnosticBar(
                        exactAlarmsOk = uiState.reliability?.exactAlarmsAllowed ?: true,
                        batteryUnconstrained = uiState.reliability?.ignoringBatteryOptimizations ?: true,
                        veilArmed = uiState.zeroPhotonVeil,
                        onClick = onOpenSettings,
                    )
                }
            }

            // 2. Active Sanctum Banner (when a sit or Liminal night is running)
            if (uiState.activePractice != ActivePracticeType.NONE) {
                item(key = "active_banner") {
                    ActiveSanctumBanner(
                        activePractice = uiState.activePractice,
                        sanctum = uiState.activeSanctum,
                        onClick = { onReturnToActiveSession(uiState.activePractice) },
                    )
                }
            }

            // 3. Rich Command Center Cards (when live data is available)
            val hasRichData = uiState.primarySequence != null || uiState.liminalSummary != null
            if (hasRichData) {
                item(key = "harness_eyebrow") {
                    SectionEyebrow(
                        label = stringResource(R.string.hub_section_harness),
                        trailing = stringResource(R.string.hub_calibrated_590nm),
                    )
                }

                uiState.primarySequence?.let { seq ->
                    item(key = "hub_primary_sadhana") {
                        PrimarySadhanaCard(
                            sequence = seq,
                            selectedDepth = selectedDepth,
                            onSelectDepth = { selectedDepth = it },
                            onStart = { onStartSequence(seq.id, selectedDepth) },
                            onTune = { onOpenSequenceEditor(seq.id) },
                        )
                    }
                }

                uiState.liminalSummary?.let { liminal ->
                    item(key = "hub_liminal_lab") {
                        LiminalGatewayCard(
                            liminal = liminal,
                            previewingTotem = uiState.previewingTotem,
                            practiceActive = uiState.activePractice != ActivePracticeType.NONE,
                            onPreviewTotem = onPreviewTotem,
                            onArmClick = onOpenLiminalTab,
                        )
                    }
                }

                uiState.primarySequence?.let { seq ->
                    val targetBreaths = seq.countTargetBreaths
                    if (targetBreaths != null) {
                        item(key = "hub_zero_look_mala") {
                            ZeroLookMalaCard(
                                targetBreaths = targetBreaths,
                                onLaunchMala = { onStartSequence(seq.id, SadhanaDepth.DAILY) },
                                onOpenSadhana = onOpenSadhanaTab,
                            )
                        }
                    }
                }

                uiState.liminalSummary?.let { liminal ->
                    item(key = "hub_acoustic_calibration") {
                        AcousticCalibrationCard(
                            liminal = liminal,
                            onCalibrate = { onOpenCalibration(liminal.profileId) },
                        )
                    }
                }

                item(key = "hub_hardware_footer") {
                    HardwareStatusFooter(
                        watchReachable = uiState.watchReachable,
                        watchTransportAvailable = uiState.watchTransportAvailable,
                        wristGateEnabled = uiState.liminalSummary?.wristGateEnabled == true && uiState.watchTransportAvailable,
                        healthAccess = uiState.healthAccess,
                    )
                }
            } else if (sortedEntries.isEmpty()) {
                item(key = "empty_hub") {
                    InstrumentCard {
                        Text(
                            text = stringResource(R.string.home_empty_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = stringResource(R.string.home_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        InstrumentPrimaryButton(
                            text = stringResource(R.string.home_open_settings),
                            onClick = onOpenSettings,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                // Fallback when rendered directly with featureEntries (e.g., standalone tests)
                items(items = sortedEntries, key = { it.id }) { entry ->
                    FeatureEntryCard(entry = entry, onClick = { onFeatureClick(entry) })
                }
            }
        }
    }
}

@Composable
private fun SystemDiagnosticBar(
    exactAlarmsOk: Boolean,
    batteryUnconstrained: Boolean,
    veilArmed: Boolean,
    onClick: () -> Unit,
) {
    RecessedWell(
        modifier =
        Modifier
            .zenMinTouchTarget()
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.cd_open_settings), onClick = onClick)
            .testTag("hub_diagnostic_bar"),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                val alarmColor = if (exactAlarmsOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                Box(
                    modifier = Modifier.size(6.dp).clip(CircleShape).background(alarmColor),
                )
                Text(
                    text = stringResource(if (exactAlarmsOk) R.string.hub_diag_exact_ok else R.string.hub_diag_exact_fix),
                    style = ZenTheme.typographyTokens.labelStatus,
                    color = alarmColor,
                    maxLines = 1,
                )
                Text(
                    text = "/",
                    style = ZenTheme.typographyTokens.labelMono,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                Text(
                    text = stringResource(if (batteryUnconstrained) R.string.hub_diag_battery_ok else R.string.hub_diag_battery_fix),
                    style = ZenTheme.typographyTokens.labelMono,
                    color = if (batteryUnconstrained) MaterialTheme.colorScheme.onSurfaceVariant else ZenTheme.colors.amberWarning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.VisibilityOff,
                    contentDescription = null,
                    tint = if (veilArmed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(if (veilArmed) R.string.hub_diag_veil_armed else R.string.hub_diag_veil_off),
                    style = ZenTheme.typographyTokens.labelStatus,
                    color = if (veilArmed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ActiveSanctumBanner(
    activePractice: ActivePracticeType,
    sanctum: ActiveSanctumUi?,
    onClick: () -> Unit,
) {
    val accent =
        if (activePractice == ActivePracticeType.LIMINAL) {
            MaterialTheme.colorScheme.secondary
        } else {
            MaterialTheme.colorScheme.primary
        }
    val fallbackTitle =
        stringResource(
            when (activePractice) {
                ActivePracticeType.SEQUENCE -> R.string.home_active_banner_sequence
                ActivePracticeType.LIMINAL -> R.string.home_active_banner_liminal
                ActivePracticeType.NONE -> R.string.home_active_banner_sequence
            },
        )
    InstrumentCard(
        onClick = onClick,
        borderColor = accent.copy(alpha = 0.55f),
        modifier = Modifier.zenMinTouchTarget().testTag("active_practice_banner"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(accent))
                    Text(
                        text = stringResource(R.string.hub_active_sanctum),
                        style = ZenTheme.typographyTokens.labelStatus,
                        color = accent,
                    )
                    if (sanctum != null) {
                        Text(
                            text = "· ${sanctum.stageBadge}",
                            style = ZenTheme.typographyTokens.labelMono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = sanctum?.title ?: fallbackTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sanctum != null) {
                    Text(
                        text = sanctum.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (sanctum != null) {
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = DurationFormatter.formatCountUp(sanctum.elapsedMs),
                        style = ZenTheme.typographyTokens.timerMedium,
                        color = accent,
                    )
                    Text(
                        text = stringResource(R.string.hub_elapsed_label),
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
        InstrumentProgressRail(
            progress = sanctum?.progress ?: 0.5f,
            color = accent,
        )
    }
}

@Composable
private fun PrimarySadhanaCard(
    sequence: HubSequenceUi,
    selectedDepth: SadhanaDepth,
    onSelectDepth: (SadhanaDepth) -> Unit,
    onStart: () -> Unit,
    onTune: () -> Unit,
) {
    val activePreview = sequence.depthPreviews.firstOrNull { it.depth == selectedDepth }
    val openSuffix = "+"
    val durationBadge = activePreview?.summary?.label(openSuffix)?.uppercase() ?: ""
    val depthLabel =
        when (selectedDepth) {
            SadhanaDepth.SHORT -> stringResource(R.string.hub_depth_short)
            SadhanaDepth.DAILY -> stringResource(R.string.hub_depth_daily)
            SadhanaDepth.DEEP -> stringResource(R.string.hub_depth_deep)
        }

    InstrumentCard(modifier = Modifier.testTag("hub_primary_sadhana_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SelfImprovement,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.hub_primary_ritual),
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = sequence.name.ifBlank { stringResource(R.string.hub_default_sadhana_name) },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (durationBadge.isNotBlank()) {
                StatusBadge(text = durationBadge)
            }
        }

        // Recessed Acoustic Snapshot
        RecessedWell(contentPadding = PaddingValues(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.hub_acoustic_profile_label),
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.outline,
                    )
                    Text(
                        text =
                        stringResource(
                            if (sequence.hasAscendingBowls) {
                                R.string.hub_ladder_bowls_spec
                            } else {
                                R.string.hub_standard_bowls_spec
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (sequence.hasPranicWave) {
                    Spacer(Modifier.width(8.dp))
                    StatusBadge(
                        text = stringResource(R.string.hub_pranic_wave_badge),
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.primary,
                        dotColor = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Inline Short · Daily · Deep Selector
        SegmentedInstrumentBar(
            options = SadhanaDepth.entries,
            selected = selectedDepth,
            onSelect = onSelectDepth,
            label = { depth ->
                val shortName =
                    when (depth) {
                        SadhanaDepth.SHORT -> "SHORT"
                        SadhanaDepth.DAILY -> "DAILY"
                        SadhanaDepth.DEEP -> "DEEP"
                    }
                val mins = sequence.depthPreviews.firstOrNull { it.depth == depth }?.summary?.label("+")
                if (mins != null) "$shortName · $mins" else shortName
            },
            optionModifier = { Modifier.testTag("hub_depth_${it.name}") },
        )

        // Primary Start CTA + Tune square button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InstrumentPrimaryButton(
                text = stringResource(R.string.hub_start_sadhana_cta, depthLabel),
                icon = Icons.Rounded.PlayArrow,
                onClick = onStart,
                modifier = Modifier.weight(1f).testTag("hub_start_sadhana"),
            )
            InstrumentIconSquare(
                icon = Icons.Rounded.Tune,
                contentDescription = stringResource(R.string.cd_tune_sequence),
                onClick = onTune,
                modifier = Modifier.testTag("hub_tune_sadhana"),
            )
        }
    }
}

@Composable
private fun LiminalGatewayCard(
    liminal: HubLiminalUi,
    previewingTotem: Boolean,
    practiceActive: Boolean,
    onPreviewTotem: () -> Unit,
    onArmClick: () -> Unit,
) {
    val startH = liminal.silenceGateMinutes / 60
    val startM = liminal.silenceGateMinutes % 60
    val endMinutes = liminal.silenceGateMinutes + 120
    val windowText = String.format("%02d:%02d — %02d:%02d", startH, startM, endMinutes / 60, endMinutes % 60)

    InstrumentCard(
        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f),
        modifier = Modifier.testTag("hub_liminal_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DarkMode,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.hub_oneiric_engine),
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Text(
                    text = stringResource(R.string.hub_liminal_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            StatusBadge(
                text = stringResource(R.string.hub_tlr_ready),
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                contentColor = MaterialTheme.colorScheme.secondary,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TelemetryRow(
                label = stringResource(R.string.hub_late_rem_window),
                value = windowText,
            )
            TelemetryRow(
                label = stringResource(R.string.hub_whisper_floor_trigger),
                value = formatHubDb(liminal.cueLevelDb),
                valueColor = MaterialTheme.colorScheme.secondary,
            )
            TelemetryRow(
                label = stringResource(R.string.hub_totem_label),
                value = liminal.totemName,
                leadingValue = {
                    Box(
                        modifier =
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary),
                    )
                },
            )
        }

        // Totem waveform + Preview trigger
        RecessedWell(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    MiniWaveformGlyph(color = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = "${liminal.profileName} · ${formatHubDb(liminal.whisperFloorDb)}",
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                InstrumentGhostButton(
                    text = stringResource(if (previewingTotem) R.string.hub_stop_preview else R.string.hub_totem_preview),
                    icon = if (previewingTotem) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                    onClick = onPreviewTotem,
                    enabled = !practiceActive || previewingTotem,
                    contentColor = MaterialTheme.colorScheme.secondary,
                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
                    modifier = Modifier.testTag("hub_totem_preview"),
                )
            }
        }

        InstrumentSecondaryButton(
            text = stringResource(R.string.hub_arm_liminal_cta),
            icon = Icons.Rounded.DarkMode,
            onClick = onArmClick,
            modifier = Modifier.fillMaxWidth().testTag("hub_arm_liminal"),
        )
    }
}

@Composable
private fun ZeroLookMalaCard(
    targetBreaths: Int,
    onLaunchMala: () -> Unit,
    onOpenSadhana: () -> Unit,
) {
    InstrumentCard(
        onClick = onOpenSadhana,
        modifier = Modifier.testTag("hub_mala_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.RadioButtonChecked,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.hub_mala_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            StatusBadge(text = stringResource(R.string.hub_mala_vol_badge))
        }
        Text(
            text = stringResource(R.string.hub_mala_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        RecessedWell(contentPadding = PaddingValues(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.hub_mala_target_label),
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.outline,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = targetBreaths.toString(),
                            style = ZenTheme.typographyTokens.cadenceMetric,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.hub_mala_breaths_unit),
                            style = ZenTheme.typographyTokens.labelMono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
                InstrumentGhostButton(
                    text = stringResource(R.string.hub_mala_launch_cta),
                    icon = Icons.Rounded.TouchApp,
                    onClick = onLaunchMala,
                    contentColor = MaterialTheme.colorScheme.primary,
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                )
            }
        }
    }
}

@Composable
private fun AcousticCalibrationCard(
    liminal: HubLiminalUi,
    onCalibrate: () -> Unit,
) {
    InstrumentCard(
        onClick = onCalibrate,
        modifier = Modifier.testTag("hub_calibration_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.hub_calibration_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            StatusBadge(text = liminal.profileName.uppercase())
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.hub_calibration_subtitle),
                    style = ZenTheme.typographyTokens.labelMono,
                    color = MaterialTheme.colorScheme.outline,
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = formatHubDb(liminal.whisperFloorDb),
                        style = ZenTheme.typographyTokens.cadenceMetric,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.hub_calibration_status),
                        style = ZenTheme.typographyTokens.labelStatus,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
            MiniLevelBars(accentColor = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun HardwareStatusFooter(
    watchReachable: Boolean?,
    watchTransportAvailable: Boolean,
    wristGateEnabled: Boolean,
    healthAccess: HealthAccess,
) {
    RecessedWell(
        contentPadding = PaddingValues(12.dp),
        modifier = Modifier.testTag("hub_hardware_footer"),
    ) {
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
                    tint = if (watchReachable == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text =
                    stringResource(
                        if (!watchTransportAvailable) {
                            R.string.hub_watch_strict_offline
                        } else {
                            when (watchReachable) {
                                true -> R.string.hub_watch_connected
                                false -> R.string.hub_watch_standby
                                null -> R.string.hub_watch_checking
                            }
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusBadge(
                text = stringResource(if (wristGateEnabled) R.string.hub_wrist_gate_armed else R.string.hub_wrist_gate_off),
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = if (wristGateEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                dotColor = if (wristGateEnabled) MaterialTheme.colorScheme.primary else null,
            )
        }
        Spacer(Modifier.height(4.dp))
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
                    imageVector = Icons.Rounded.HealthAndSafety,
                    contentDescription = null,
                    tint = if (healthAccess == HealthAccess.GRANTED) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text =
                    stringResource(
                        when (healthAccess) {
                            HealthAccess.GRANTED -> R.string.hub_health_synced
                            HealthAccess.NOT_GRANTED -> R.string.hub_health_optional
                            HealthAccess.UNAVAILABLE -> R.string.hub_health_unavailable
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(R.string.hub_on_device_badge),
                    style = ZenTheme.typographyTokens.labelStatus,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MiniWaveformGlyph(color: androidx.compose.ui.graphics.Color) {
    val heights = listOf(0.35f, 0.7f, 1.0f, 0.55f, 0.8f, 0.3f)
    Canvas(modifier = Modifier.size(width = 36.dp, height = 18.dp)) {
        val barWidth = 3.dp.toPx()
        val gap = (size.width - barWidth * heights.size) / (heights.size - 1)
        heights.forEachIndexed { idx, frac ->
            val h = size.height * frac
            val x = idx * (barWidth + gap)
            val y = (size.height - h) / 2f
            drawRoundRect(
                color = color.copy(alpha = 0.55f + frac * 0.45f),
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
private fun MiniLevelBars(accentColor: androidx.compose.ui.graphics.Color) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val heights = listOf(0.35f, 0.55f, 0.4f, 0.9f, 0.45f)
    Canvas(modifier = Modifier.size(width = 44.dp, height = 24.dp)) {
        val barWidth = 5.dp.toPx()
        val gap = (size.width - barWidth * heights.size) / (heights.size - 1)
        heights.forEachIndexed { idx, frac ->
            val h = size.height * frac
            val x = idx * (barWidth + gap)
            drawRoundRect(
                color = if (idx == 2) accentColor else track,
                topLeft = Offset(x, size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
private fun FeatureEntryCard(
    entry: FeatureEntry,
    onClick: () -> Unit,
) {
    InstrumentCard(
        onClick = onClick,
        modifier = Modifier.zenMinTouchTarget().testTag("feature_card_${entry.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(entry.titleRes),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(entry.subtitleRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatHubDb(db: Float): String {
    val n = db.roundToInt()
    return if (n < 0) "−${-n} dB" else "$n dB"
}
