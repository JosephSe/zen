package dev.zen.feature.liminal.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.audio.BellCatalog
import dev.zen.core.common.AudioOutput
import dev.zen.core.designsystem.component.SingleChoiceRow
import dev.zen.core.designsystem.component.VolumeKeysAdjust
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.AcousticLevels
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.ui.formatDb
import dev.zen.feature.liminal.ui.formatPercent

@Composable
fun AcousticProfileRouteScreen(
    viewModel: AcousticProfileViewModel,
    onBack: () -> Unit,
    onCalibrate: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    VolumeKeysAdjust(state.profile?.audioOutput)
    // Stop a test totem when navigating to Calibration so the 3 s silence starts quiet.
    DisposableEffect(viewModel) { onDispose { viewModel.stopPreview() } }
    AcousticProfileScreen(
        state = state,
        onBack = onBack,
        onNameChange = viewModel::onNameChange,
        onTotemSelected = viewModel::onTotemSelected,
        onOutputSelected = viewModel::onOutputSelected,
        onBoostCommitted = viewModel::onBoostCommitted,
        onTest = viewModel::testNextToPillow,
        onCalibrate = { state.profile?.let { onCalibrate(it.id) } },
        onDelete = { viewModel.delete(onDeleted = onBack) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AcousticProfileScreen(
    state: AcousticProfileUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onTotemSelected: (String) -> Unit,
    onOutputSelected: (AudioOutput) -> Unit,
    onBoostCommitted: (Float) -> Unit,
    onTest: () -> Unit,
    onCalibrate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.profile_title)) },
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
        val profile = state.profile
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ZenDimens.ScreenPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            when {
                state.loading -> Unit

                profile == null ->
                    Text(
                        text = stringResource(R.string.profile_missing),
                        modifier = Modifier.testTag("profile_missing"),
                    )

                else ->
                    ProfileForm(
                        state = state,
                        profile = profile,
                        onNameChange = onNameChange,
                        onTotemSelected = onTotemSelected,
                        onOutputSelected = onOutputSelected,
                        onBoostCommitted = onBoostCommitted,
                        onTest = onTest,
                        onCalibrate = onCalibrate,
                        onDelete = onDelete,
                    )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileForm(
    state: AcousticProfileUiState,
    profile: AcousticProfile,
    onNameChange: (String) -> Unit,
    onTotemSelected: (String) -> Unit,
    onOutputSelected: (AudioOutput) -> Unit,
    onBoostCommitted: (Float) -> Unit,
    onTest: () -> Unit,
    onCalibrate: () -> Unit,
    onDelete: () -> Unit,
) {
    OutlinedTextField(
        value = state.nameInput,
        onValueChange = onNameChange,
        label = { Text(stringResource(R.string.profile_name_label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("profile_name"),
    )

    Section(title = stringResource(R.string.profile_totem_heading)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BellCatalog.totems.forEach { totem ->
                FilterChip(
                    selected = profile.totemSoundId == totem.id,
                    onClick = { onTotemSelected(totem.id) },
                    label = { Text(totem.displayName) },
                    modifier = Modifier.zenMinTouchTarget().testTag("profile_totem_${totem.id}"),
                )
            }
        }
    }

    Section(title = stringResource(R.string.profile_output_heading)) {
        SingleChoiceRow(
            options = AudioOutput.entries,
            selected = profile.audioOutput,
            onSelect = onOutputSelected,
            label = { output ->
                stringResource(
                    when (output) {
                        AudioOutput.ALARM -> R.string.profile_output_alarm
                        AudioOutput.MEDIA -> R.string.profile_output_media
                    },
                )
            },
            optionModifier = { output -> Modifier.testTag("profile_output_${output.name}") },
        )
    }

    Section(title = stringResource(R.string.profile_floor_heading)) {
        Text(
            text = stringResource(R.string.profile_floor_value, formatDb(profile.whisperFloorDb), formatPercent(profile.whisperFloorDb)),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.testTag("profile_floor"),
        )
        Text(
            text = stringResource(R.string.profile_floor_step, profile.calibratedStreamStep),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.streamChangedSinceCalibration) {
            Text(
                text = stringResource(R.string.profile_stream_changed, state.streamStep.current, state.streamStep.max, profile.calibratedStreamStep),
                style = MaterialTheme.typography.bodyMedium,
                color = ZenTheme.colors.amberWarning,
                modifier = Modifier.testTag("profile_stream_warning"),
            )
        }
        Button(onClick = onCalibrate, modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("profile_calibrate")) {
            Text(stringResource(R.string.profile_calibrate))
        }
    }

    val boostHeading = stringResource(R.string.profile_boost_heading)
    Section(title = boostHeading) {
        var boost by remember(profile.cueBoostDb) { mutableFloatStateOf(profile.cueBoostDb) }
        val cueDb = AcousticLevels.cueLevelDb(profile.whisperFloorDb, boost)
        val boostText = stringResource(R.string.profile_boost_value, formatDb(boost, signed = true), formatDb(cueDb), formatPercent(cueDb))
        Text(
            text = boostText,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag("profile_boost_value"),
        )
        Slider(
            value = boost,
            onValueChange = { boost = AcousticLevels.clampBoost(it) },
            onValueChangeFinished = { onBoostCommitted(boost) },
            valueRange = AcousticLevels.MIN_BOOST_DB..AcousticLevels.MAX_BOOST_DB,
            steps = ((AcousticLevels.MAX_BOOST_DB - AcousticLevels.MIN_BOOST_DB) / AcousticLevels.BOOST_STEP_DB).toInt() - 1,
            modifier =
            Modifier
                .fillMaxWidth()
                .zenMinTouchTarget()
                .semantics {
                    contentDescription = boostHeading
                    stateDescription = boostText
                }.testTag("profile_boost_slider"),
        )
        OutlinedButton(onClick = onTest, modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("profile_test")) {
            Text(stringResource(R.string.profile_test))
        }
    }

    if (state.canDelete) {
        // A calibration takes a quiet room and a few minutes at the pillow, so a stray tap must not undo it.
        var confirming by rememberSaveable { mutableStateOf(false) }
        TextButton(onClick = { confirming = true }, modifier = Modifier.zenMinTouchTarget().testTag("profile_delete")) {
            Text(stringResource(R.string.profile_delete), color = MaterialTheme.colorScheme.error)
        }
        if (confirming) {
            AlertDialog(
                onDismissRequest = { confirming = false },
                title = { Text(stringResource(R.string.profile_delete_title, state.profile?.name.orEmpty())) },
                text = { Text(stringResource(R.string.profile_delete_body)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirming = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("profile_delete_confirm"),
                    ) {
                        Text(stringResource(R.string.profile_delete_confirm), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirming = false }, modifier = Modifier.testTag("profile_delete_cancel")) {
                        Text(stringResource(R.string.profile_delete_cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}
