package dev.zen.app.ui.settings

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.app.R
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.ThemeMode
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.InstrumentGhostButton
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.SectionEyebrow
import dev.zen.core.designsystem.component.StatusBadge
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.core.scheduling.ReliabilityFix
import kotlin.math.roundToInt

private val DimDelayOptionsSeconds = listOf(2, 5, 10, 15, 30)

@Composable
fun SettingsRouteScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenWatchSetup: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The muted-stream banner says to raise it with the volume keys: while it shows, they do.
    VolumeKeysAdjust(uiState.settings.audioOutput.takeIf { uiState.isOutputMuted })
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshReliability()
        onPauseOrDispose { }
    }

    SettingsScreen(
        uiState = uiState,
        onFixReliability = { fix ->
            try {
                context.startActivity(viewModel.fixIntent(fix))
            } catch (_: ActivityNotFoundException) {
                // Some OEM builds lack a deep link; nothing else to do from here.
            }
        },
        onBack = onBack,
        onThemeSelected = viewModel::onThemeSelected,
        onAutoNightAmberChanged = viewModel::onAutoNightAmberChanged,
        onBellVolumeChanged = viewModel::onBellVolumeChanged,
        onBellVolumePreview = viewModel::onBellVolumePreview,
        onAudioOutputChanged = viewModel::onAudioOutputChanged,
        onVibrateWithBellChanged = viewModel::onVibrateWithBellChanged,
        onKeepScreenOnChanged = viewModel::onKeepScreenOnChanged,
        onZeroPhotonVeilChanged = viewModel::onZeroPhotonVeilChanged,
        onDimAfterSecondsChanged = viewModel::onDimAfterSecondsChanged,
        onShowCompletionNotificationChanged = viewModel::onShowCompletionNotificationChanged,
        modifier = modifier,
        onOpenWatchSetup = onOpenWatchSetup,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onBack: () -> Unit,
    onThemeSelected: (ThemeMode) -> Unit,
    onAutoNightAmberChanged: (Boolean) -> Unit,
    onBellVolumeChanged: (Float) -> Unit,
    onAudioOutputChanged: (AudioOutput) -> Unit,
    onVibrateWithBellChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
    onZeroPhotonVeilChanged: (Boolean) -> Unit,
    onDimAfterSecondsChanged: (Int) -> Unit,
    onShowCompletionNotificationChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onBellVolumePreview: () -> Unit = {},
    onFixReliability: (ReliabilityFix) -> Unit = {},
    onOpenWatchSetup: () -> Unit = {},
) {
    val settings = uiState.settings

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier =
                        Modifier
                            .zenMinTouchTarget()
                            .testTag("settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                        )
                    }
                },
                colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding =
            PaddingValues(
                horizontal = ZenDimens.ScreenPadding,
                vertical = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Appearance & Night Hygiene Card
            item(key = "card_appearance") {
                InstrumentCard {
                    SectionEyebrow(
                        label = stringResource(R.string.settings_section_appearance),
                        dotColor = MaterialTheme.colorScheme.primary,
                        labelColor = MaterialTheme.colorScheme.primary,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.settings_theme_label),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val labelRes =
                                    when (mode) {
                                        ThemeMode.CALM_DARK -> R.string.settings_theme_calm_dark
                                        ThemeMode.NIGHT_AMBER -> R.string.settings_theme_night_amber
                                        ThemeMode.SYSTEM -> R.string.settings_theme_system
                                        ThemeMode.DYNAMIC -> R.string.settings_theme_dynamic
                                    }
                                FilterChip(
                                    selected = settings.theme == mode,
                                    onClick = { onThemeSelected(mode) },
                                    modifier =
                                    Modifier
                                        .zenMinTouchTarget()
                                        .testTag("theme_mode_${mode.name}"),
                                    label = { Text(text = stringResource(labelRes)) },
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = ZenTheme.colors.cardBorder.copy(alpha = 0.6f))
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_auto_night_amber_title),
                        subtitle = stringResource(R.string.settings_auto_night_amber_subtitle),
                        checked = settings.autoNightAmber,
                        onCheckedChange = onAutoNightAmberChanged,
                        switchTestTag = "auto_night_amber_switch",
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_keep_screen_on_title),
                        subtitle = stringResource(R.string.settings_keep_screen_on_subtitle),
                        checked = settings.keepScreenOn,
                        onCheckedChange = onKeepScreenOnChanged,
                        switchTestTag = "keep_screen_on_switch",
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_zero_photon_veil_title),
                        subtitle = stringResource(R.string.settings_zero_photon_veil_subtitle),
                        checked = settings.zeroPhotonVeil,
                        onCheckedChange = onZeroPhotonVeilChanged,
                        switchTestTag = "zero_photon_veil_switch",
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.settings_dim_after_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DimDelayOptionsSeconds.forEach { seconds ->
                                FilterChip(
                                    selected = settings.dimAfterSeconds == seconds,
                                    onClick = { onDimAfterSecondsChanged(seconds) },
                                    enabled = settings.zeroPhotonVeil,
                                    modifier =
                                    Modifier
                                        .zenMinTouchTarget()
                                        .testTag("dim_after_$seconds"),
                                    label = {
                                        Text(
                                            text = "$seconds s",
                                            style = ZenTheme.typographyTokens.timerCompact,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Audio & Haptics Card
            item(key = "card_audio") {
                InstrumentCard {
                    SectionEyebrow(
                        label = stringResource(R.string.settings_section_audio),
                        labelColor = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.settings_audio_scope),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("settings_audio_scope"),
                    )
                    RecessedWell {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.settings_bell_volume_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "${settings.bellVolumePct.roundToInt()}%",
                                style = ZenTheme.typographyTokens.timerCompact,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        val volumeLabel = stringResource(R.string.settings_bell_volume_title)
                        val volumeState = stringResource(R.string.settings_bell_volume_state, settings.bellVolumePct.roundToInt())
                        Slider(
                            value = settings.bellVolumePct.coerceIn(1f, 100f),
                            onValueChange = onBellVolumeChanged,
                            onValueChangeFinished = onBellVolumePreview,
                            valueRange = 1f..100f,
                            modifier =
                            Modifier
                                .fillMaxWidth()
                                .zenMinTouchTarget()
                                .semantics {
                                    contentDescription = volumeLabel
                                    stateDescription = volumeState
                                }.testTag("bell_volume_slider"),
                        )
                    }
                    if (uiState.isOutputMuted) {
                        MutedOutputBanner(output = settings.audioOutput)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.settings_audio_output_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AudioOutput.entries.forEach { output ->
                                val labelRes =
                                    when (output) {
                                        AudioOutput.ALARM -> R.string.settings_audio_output_alarm
                                        AudioOutput.MEDIA -> R.string.settings_audio_output_media
                                    }
                                FilterChip(
                                    selected = settings.audioOutput == output,
                                    onClick = { onAudioOutputChanged(output) },
                                    modifier =
                                    Modifier
                                        .zenMinTouchTarget()
                                        .testTag("audio_output_${output.name}"),
                                    label = { Text(text = stringResource(labelRes)) },
                                )
                            }
                        }
                    }
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_vibrate_with_bell_title),
                        subtitle = stringResource(R.string.settings_vibrate_with_bell_subtitle),
                        checked = settings.vibrateWithBell,
                        onCheckedChange = onVibrateWithBellChanged,
                        switchTestTag = "vibrate_with_bell_switch",
                    )
                }
            }

            // Pixel Watch Card
            item(key = "card_watch") {
                InstrumentCard(borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)) {
                    SectionEyebrow(
                        label = stringResource(R.string.settings_section_watch),
                        labelColor = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = stringResource(R.string.settings_watch_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    InstrumentGhostButton(
                        text = stringResource(R.string.settings_watch_setup),
                        onClick = onOpenWatchSetup,
                        contentColor = MaterialTheme.colorScheme.secondary,
                        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth().testTag("settings_watch_setup"),
                    )
                }
            }

            // Notifications Card
            item(key = "card_notifications") {
                InstrumentCard {
                    SectionEyebrow(
                        label = stringResource(R.string.settings_section_notifications),
                        labelColor = MaterialTheme.colorScheme.primary,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_completion_notification_title),
                        subtitle = stringResource(R.string.settings_completion_notification_subtitle),
                        checked = settings.showCompletionNotification,
                        onCheckedChange = onShowCompletionNotificationChanged,
                        switchTestTag = "completion_notification_switch",
                    )
                }
            }

            // Background Reliability Card
            uiState.reliability?.let { reliability ->
                item(key = "card_reliability") {
                    InstrumentCard {
                        SectionEyebrow(
                            label = stringResource(R.string.settings_section_reliability),
                            trailing = if (reliability.allGood) "ALL READY" else "NEEDS FIX",
                            dotColor = if (reliability.allGood) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            labelColor = MaterialTheme.colorScheme.primary,
                            trailingColor = if (reliability.allGood) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text =
                            stringResource(
                                if (reliability.allGood) R.string.settings_reliability_all_good else R.string.settings_reliability_needs_attention,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ReliabilityRow(
                            title = stringResource(R.string.settings_reliability_exact_alarms),
                            ok = reliability.exactAlarmsAllowed,
                            onFix = { onFixReliability(ReliabilityFix.EXACT_ALARMS) },
                            testTag = "reliability_exact_alarms",
                        )
                        ReliabilityRow(
                            title = stringResource(R.string.settings_reliability_battery),
                            ok = reliability.ignoringBatteryOptimizations,
                            onFix = { onFixReliability(ReliabilityFix.BATTERY_OPTIMIZATION) },
                            testTag = "reliability_battery",
                        )
                        ReliabilityRow(
                            title = stringResource(R.string.settings_reliability_notifications),
                            ok = reliability.notificationsEnabled,
                            onFix = { onFixReliability(ReliabilityFix.NOTIFICATIONS) },
                            testTag = "reliability_notifications",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReliabilityRow(
    title: String,
    ok: Boolean,
    onFix: () -> Unit,
    testTag: String,
) {
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
            .testTag(testTag),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(if (ok) R.string.settings_reliability_ok else R.string.settings_reliability_not_ok),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!ok) {
            TextButton(onClick = onFix, modifier = Modifier.zenMinTouchTarget()) {
                Text(text = stringResource(R.string.settings_reliability_fix))
            }
        } else {
            StatusBadge(
                text = "OK",
                contentColor = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun MutedOutputBanner(output: AudioOutput) {
    val streamName =
        stringResource(
            when (output) {
                AudioOutput.ALARM -> R.string.settings_audio_output_alarm
                AudioOutput.MEDIA -> R.string.settings_audio_output_media
            },
        )
    RecessedWell(borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.6f)) {
        Row(
            modifier = Modifier.fillMaxWidth().testTag("muted_output_warning"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
            Text(
                text = stringResource(R.string.settings_output_muted, streamName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String,
) {
    // The whole row is the switch: one TalkBack stop reading its title, subtitle and state, and a
    // tap anywhere on it toggles.
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .testTag(switchTestTag)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.zenMinTouchTarget(),
        )
    }
}
