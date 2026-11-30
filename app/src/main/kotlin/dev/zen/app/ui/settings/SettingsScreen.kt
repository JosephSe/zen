package dev.zen.app.ui.settings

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.app.R
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.ThemeMode
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import kotlin.math.roundToInt

private val DimDelayOptionsSeconds = listOf(2, 5, 10, 15, 30)

@Composable
fun SettingsRouteScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SettingsScreen(
        uiState = uiState,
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
            item(key = "section_appearance") {
                SectionHeader(text = stringResource(R.string.settings_section_appearance))
            }

            item(key = "theme_selector") {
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
            }

            item(key = "auto_night_amber") {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_night_amber_title),
                    subtitle = stringResource(R.string.settings_auto_night_amber_subtitle),
                    checked = settings.autoNightAmber,
                    onCheckedChange = onAutoNightAmberChanged,
                    switchTestTag = "auto_night_amber_switch",
                )
            }

            item(key = "keep_screen_on") {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_keep_screen_on_title),
                    subtitle = stringResource(R.string.settings_keep_screen_on_subtitle),
                    checked = settings.keepScreenOn,
                    onCheckedChange = onKeepScreenOnChanged,
                    switchTestTag = "keep_screen_on_switch",
                )
            }

            item(key = "zero_photon_veil") {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_zero_photon_veil_title),
                    subtitle = stringResource(R.string.settings_zero_photon_veil_subtitle),
                    checked = settings.zeroPhotonVeil,
                    onCheckedChange = onZeroPhotonVeilChanged,
                    switchTestTag = "zero_photon_veil_switch",
                )
            }

            item(key = "dim_after_seconds") {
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

            item(key = "divider_audio") {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            item(key = "section_audio") {
                SectionHeader(text = stringResource(R.string.settings_section_audio))
            }

            item(key = "bell_volume") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                    Slider(
                        value = settings.bellVolumePct.coerceIn(1f, 100f),
                        onValueChange = onBellVolumeChanged,
                        onValueChangeFinished = onBellVolumePreview,
                        valueRange = 1f..100f,
                        modifier =
                        Modifier
                            .fillMaxWidth()
                            .zenMinTouchTarget()
                            .testTag("bell_volume_slider"),
                    )
                }
            }

            if (uiState.isOutputMuted) {
                item(key = "muted_output_warning") {
                    MutedOutputBanner(output = settings.audioOutput)
                }
            }

            item(key = "audio_output") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_audio_output_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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
            }

            item(key = "vibrate_with_bell") {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_vibrate_with_bell_title),
                    subtitle = stringResource(R.string.settings_vibrate_with_bell_subtitle),
                    checked = settings.vibrateWithBell,
                    onCheckedChange = onVibrateWithBellChanged,
                    switchTestTag = "vibrate_with_bell_switch",
                )
            }

            item(key = "divider_notifications") {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            item(key = "section_notifications") {
                SectionHeader(text = stringResource(R.string.settings_section_notifications))
            }

            item(key = "completion_notification") {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_completion_notification_title),
                    subtitle = stringResource(R.string.settings_completion_notification_subtitle),
                    checked = settings.showCompletionNotification,
                    onCheckedChange = onShowCompletionNotificationChanged,
                    switchTestTag = "completion_notification_switch",
                )
            }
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

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String,
) {
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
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
            onCheckedChange = onCheckedChange,
            modifier =
            Modifier
                .zenMinTouchTarget()
                .testTag(switchTestTag),
        )
    }
}
