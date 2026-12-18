package dev.zen.app.ui.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import dev.zen.core.common.LightPolicy
import dev.zen.core.common.ThemeMode
import dev.zen.core.designsystem.component.InstrumentAxis
import dev.zen.core.designsystem.component.NightSafeSheet
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeHeader
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.PracticeSection
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.StatusBadge
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.core.scheduling.ReliabilityFix
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import dev.zen.core.common.BuildConfig as Trials

private val DimDelayOptionsSeconds = listOf(2, 5, 10, 15, 30)

@Composable
fun SettingsRouteScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenWatchSetup: () -> Unit = {},
) {
    var mode by remember { mutableStateOf<String?>(null) }
    var phrase by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf<String?>(null) }
    val createArchive = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val secret = phrase.toCharArray()
        phrase = ""
        mode = null
        confirmed = false
        if (uri != null && secret.isNotEmpty()) viewModel.exportCapsule(secret, uri) { note = it } else secret.fill('\u0000')
    }
    val openArchive = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val secret = phrase.toCharArray()
        phrase = ""
        mode = null
        confirmed = false
        if (uri != null && secret.isNotEmpty()) viewModel.importCapsule(secret, uri) { note = it } else secret.fill('\u0000')
    }
    if (mode == "restore" && !confirmed) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                phrase = ""
                mode = null
            },
            title = { Text("Replace everything on this device?") },
            text = { Text("Restore replaces the practices, nights, and recordings on this phone. The previous copy is kept only if the restore fails.") },
            confirmButton = {
                TextButton({ confirmed = true }, Modifier.testTag("capsule_replace_confirm")) { Text("Replace") }
            },
            dismissButton = {
                TextButton({
                    phrase = ""
                    mode = null
                }) { Text("Cancel") }
            },
        )
    } else if (mode != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                phrase = ""
                mode = null
                confirmed = false
            },
            title = { Text(if (mode == "seal") "Seal local archive" else "Restore from archive") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    label = { Text("Passphrase") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.testTag("capsule_passphrase"),
                )
            },
            confirmButton = {
                TextButton({
                    if (mode == "seal") createArchive.launch("zen.zencapsule") else openArchive.launch(arrayOf("*/*"))
                }, Modifier.testTag("capsule_confirm")) { Text("Continue") }
            },
            dismissButton = {
                TextButton({
                    phrase = ""
                    mode = null
                    confirmed = false
                }) { Text("Cancel") }
            },
        )
    }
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
        onThemeSelected = { viewModel.onThemeSelected(it) },
        onAutoNightAmberChanged = viewModel::onAutoNightAmberChanged,
        onBellVolumeChanged = viewModel::onBellVolumeChanged,
        onBellVolumePreview = viewModel::onBellVolumePreview,
        onAudioOutputChanged = viewModel::onAudioOutputChanged,
        onVibrateWithBellChanged = viewModel::onVibrateWithBellChanged,
        onKeepScreenOnChanged = viewModel::onKeepScreenOnChanged,
        onPostBellAfterglowChanged = viewModel::onPostBellAfterglowChanged,
        onFeelMyPlaceChanged = viewModel::onFeelMyPlaceChanged,
        onZeroPhotonVeilChanged = viewModel::onZeroPhotonVeilChanged,
        onDimAfterSecondsChanged = viewModel::onDimAfterSecondsChanged,
        onShowCompletionNotificationChanged = viewModel::onShowCompletionNotificationChanged,
        onLatchNightSafe = viewModel::onLatchNightSafe,
        onReleaseNightSafeLatch = viewModel::onReleaseNightSafeLatch,
        onNightWindowChanged = viewModel::onNightWindowChanged,
        onSealArchive = { mode = "seal" },
        onRestoreArchive = { mode = "restore" },
        archiveNote = note,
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
    onPostBellAfterglowChanged: (Boolean) -> Unit = {},
    onFeelMyPlaceChanged: (Boolean) -> Unit = {},
    onZeroPhotonVeilChanged: (Boolean) -> Unit,
    onDimAfterSecondsChanged: (Int) -> Unit,
    onShowCompletionNotificationChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onBellVolumePreview: () -> Unit = {},
    onFixReliability: (ReliabilityFix) -> Unit = {},
    onOpenWatchSetup: () -> Unit = {},
    onLatchNightSafe: () -> Unit = {},
    onReleaseNightSafeLatch: () -> Unit = {},
    onNightWindowChanged: (Int, Int) -> Unit = { _, _ -> },
    onSealArchive: () -> Unit = {},
    onRestoreArchive: () -> Unit = {},
    archiveNote: String? = null,
) {
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.onBackground,
        selectedLabelColor = MaterialTheme.colorScheme.background,
    )
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var menu by rememberSaveable { mutableStateOf(false) }
    val sections = buildList {
        add(R.string.settings_section_appearance)
        add(R.string.settings_section_sovereignty)
        add(R.string.settings_section_audio)
        add(R.string.settings_section_watch)
        add(R.string.settings_section_notifications)
        if (uiState.reliability != null) add(R.string.settings_section_reliability)
    }
    val settings = uiState.settings
    var showSovereigntySheet by rememberSaveable { mutableStateOf(false) }
    val spacing = ZenTheme.spacing

    if (showSovereigntySheet) {
        NightSafeSheet(
            title = stringResource(R.string.settings_sovereignty_sheet_title),
            onDismissRequest = { showSovereigntySheet = false },
            dismissLabel = stringResource(R.string.settings_sovereignty_sheet_close),
            modifier = Modifier.testTag("settings_sovereignty_sheet"),
        ) {
            Text(
                text = stringResource(R.string.settings_sovereignty_summary),
                style = ZenTheme.typographyTokens.secondaryReadable,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.settings_sovereignty_external_backups),
                style = ZenTheme.typographyTokens.secondaryReadable,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            InstrumentAxis()
            Text(
                text = stringResource(R.string.settings_watch_body),
                style = ZenTheme.typographyTokens.secondaryReadable,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            InstrumentAxis()
            Text(
                text =
                stringResource(
                    if (settings.nightSafeLatched) {
                        R.string.settings_night_latch_active
                    } else {
                        R.string.settings_night_latch_inactive
                    },
                ),
                style = ZenTheme.typographyTokens.secondaryReadable,
                color = MaterialTheme.colorScheme.onSurface,
            )
            PracticeButton(
                label =
                stringResource(
                    if (settings.nightSafeLatched) {
                        R.string.settings_use_daytime_light
                    } else {
                        R.string.settings_latch_night_safe
                    },
                ),
                onClick = {
                    if (settings.nightSafeLatched) {
                        onReleaseNightSafeLatch()
                    } else {
                        onLatchNightSafe()
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("sheet_night_latch_primary_action"),
            )
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Column {
                PracticeHeader(
                    title = stringResource(R.string.settings_title),
                    backLabel = stringResource(R.string.cd_navigate_back),
                    onBack = onBack,
                    modifier = Modifier.testTag("settings_quiet_header"),
                    backModifier = Modifier.testTag("settings_back_button"),
                    actions = {
                        IconButton({ showSovereigntySheet = true }, Modifier.testTag("settings_open_sovereignty_sheet")) {
                            Icon(Icons.Rounded.Lock, stringResource(R.string.settings_sovereignty_sheet_title))
                        }
                        Box {
                            IconButton({ menu = true }, Modifier.testTag("settings_sections")) {
                                Icon(Icons.Rounded.Menu, stringResource(R.string.settings_jump))
                            }
                            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                sections.forEachIndexed { index, label ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(label)) },
                                        modifier = Modifier.testTag("settings_jump_$index"),
                                        onClick = {
                                            menu = false
                                            scope.launch { list.scrollToItem(index) }
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
                InstrumentAxis(modifier = Modifier.testTag("settings_header_axis"))
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            state = list,
            modifier =
            Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding =
            PaddingValues(
                horizontal = spacing.pageGutter,
                vertical = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Appearance & Night Hygiene Card
            item(key = "card_appearance") {
                PracticeSection(stringResource(R.string.settings_section_appearance)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.settings_theme_label),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (ZenTheme.lightPolicy == LightPolicy.NIGHT_SAFE) {
                                TextButton(
                                    onClick = onReleaseNightSafeLatch,
                                    modifier = Modifier.zenMinTouchTarget().testTag("appearance_use_daytime_light"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_use_daytime_light),
                                        style = ZenTheme.typographyTokens.instrumentLabel,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val labelRes =
                                    when (mode) {
                                        ThemeMode.CALM_DARK -> R.string.settings_theme_calm_dark
                                        ThemeMode.PAPER -> R.string.settings_theme_paper
                                        ThemeMode.NIGHT_AMBER -> R.string.settings_theme_night_amber
                                        ThemeMode.SYSTEM -> R.string.settings_theme_system
                                        ThemeMode.DYNAMIC -> R.string.settings_theme_dynamic
                                    }
                                FilterChip(
                                    colors = chipColors,
                                    shape = CircleShape,
                                    selected = settings.theme == mode,
                                    onClick = { onThemeSelected(mode) },
                                    modifier =
                                    Modifier
                                        .zenMinTouchTarget(spacing.minControlHeight)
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
                    SettingsSwitchRow(
                        title = "Sit inside the closing bell",
                        subtitle = "Keep the screen black until the bowl reaches silence, plus a short breath. Off until you turn it on.",
                        checked = settings.postBellAfterglow,
                        onCheckedChange = onPostBellAfterglowChanged,
                        switchTestTag = "post_bell_afterglow_switch",
                    )
                    if (Trials.WHISPER) {
                        SettingsSwitchRow(
                            title = "Feel my place",
                            subtitle = "A half-second hold on a counted sit answers with soft pulses and leaves the screen black.",
                            checked = settings.feelMyPlace,
                            onCheckedChange = onFeelMyPlaceChanged,
                            switchTestTag = "feel_my_place_switch",
                        )
                    }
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
                                    colors = chipColors,
                                    shape = CircleShape,
                                    selected = settings.dimAfterSeconds == seconds,
                                    onClick = { onDimAfterSecondsChanged(seconds) },
                                    enabled = settings.zeroPhotonVeil,
                                    modifier =
                                    Modifier
                                        .zenMinTouchTarget(spacing.minControlHeight)
                                        .testTag("dim_after_$seconds"),
                                    label = {
                                        Text(
                                            text = "$seconds s",
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    if (settings.autoNightAmber) {
                        val startHour = settings.nightWindowStartMinutes / 60
                        val endHour = settings.nightWindowEndMinutes / 60
                        Column(
                            modifier = Modifier.fillMaxWidth().testTag("settings_night_window"),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text =
                                "Night schedule: %02d:00–%02d:00 (used for Night-safe light & Tonight suggestion)"
                                    .format(startHour, endHour),
                                style = ZenTheme.typographyTokens.secondaryReadable,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    Triple("21:00–07:00", 21 * 60, 7 * 60),
                                    Triple("22:00–06:00", 22 * 60, 6 * 60),
                                    Triple("20:00–05:00", 20 * 60, 5 * 60),
                                    Triple("09:00–17:00", 9 * 60, 17 * 60),
                                ).forEach { (label, startMin, endMin) ->
                                    val selected =
                                        settings.nightWindowStartMinutes == startMin &&
                                            settings.nightWindowEndMinutes == endMin
                                    FilterChip(
                                        colors = chipColors,
                                        shape = CircleShape,
                                        selected = selected,
                                        onClick = { onNightWindowChanged(startMin, endMin) },
                                        label = { Text(label) },
                                        modifier =
                                        Modifier
                                            .zenMinTouchTarget(spacing.minControlHeight)
                                            .testTag("night_window_${startMin}_$endMin"),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // U1.1 / U1.2 / U1.3 Pilot: Privacy & Closed Light Sovereignty section
            item(key = "card_sovereignty") {
                Column(
                    modifier = Modifier.fillMaxWidth().testTag("settings_sovereignty_section"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_section_sovereignty),
                        style = PracticeHeading,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text =
                        stringResource(
                            if (settings.nightSafeLatched) {
                                R.string.settings_night_latch_active
                            } else {
                                R.string.settings_sovereignty_summary
                            },
                        ),
                        style = ZenTheme.typographyTokens.secondaryReadable,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PracticeButton(
                        label =
                        stringResource(
                            if (settings.nightSafeLatched) {
                                R.string.settings_use_daytime_light
                            } else {
                                R.string.settings_latch_night_safe
                            },
                        ),
                        onClick = {
                            if (settings.nightSafeLatched) {
                                onReleaseNightSafeLatch()
                            } else {
                                onLatchNightSafe()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("settings_night_latch_primary_action"),
                    )
                    TextButton(
                        onClick = { showSovereigntySheet = true },
                        modifier =
                        Modifier
                            .zenMinTouchTarget(spacing.minControlHeight)
                            .testTag("settings_inspect_sovereignty"),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_sovereignty_open_sheet),
                            style = ZenTheme.typographyTokens.instrumentLabel,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    TextButton(onSealArchive, Modifier.testTag("capsule_seal")) { Text("Seal local archive") }
                    TextButton(onRestoreArchive, Modifier.testTag("capsule_restore")) { Text("Restore from archive") }
                    archiveNote?.let { Text(it, Modifier.testTag("capsule_note")) }
                    InstrumentAxis(modifier = Modifier.testTag("settings_sovereignty_axis"))
                }
            }

            // Audio & Haptics Card
            item(key = "card_audio") {
                PracticeSection(stringResource(R.string.settings_section_audio)) {
                    Text(
                        text = stringResource(R.string.settings_audio_scope),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("settings_audio_scope"),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                style = MaterialTheme.typography.labelLarge,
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
                                .zenMinTouchTarget(spacing.minControlHeight)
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
                                    colors = chipColors,
                                    shape = CircleShape,
                                    selected = settings.audioOutput == output,
                                    onClick = { onAudioOutputChanged(output) },
                                    modifier =
                                    Modifier
                                        .zenMinTouchTarget(spacing.minControlHeight)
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
                PracticeSection(stringResource(R.string.settings_section_watch)) {
                    Text(
                        text = stringResource(R.string.settings_watch_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onOpenWatchSetup, Modifier.fillMaxWidth().testTag("settings_watch_setup")) {
                        Text(stringResource(R.string.settings_watch_setup))
                    }
                }
            }

            // Notifications Card
            item(key = "card_notifications") {
                PracticeSection(stringResource(R.string.settings_section_notifications)) {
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
                    PracticeSection(stringResource(R.string.settings_section_reliability)) {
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
    val minHeight = ZenTheme.spacing.minControlHeight
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget(minHeight)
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
            TextButton(onClick = onFix, modifier = Modifier.zenMinTouchTarget(minHeight)) {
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
    val minHeight = ZenTheme.spacing.minControlHeight
    // The whole row is the switch: one TalkBack stop reading its title, subtitle and state, and a
    // tap anywhere on it toggles.
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget(minHeight)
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
            modifier = Modifier.zenMinTouchTarget(minHeight),
        )
    }
}
