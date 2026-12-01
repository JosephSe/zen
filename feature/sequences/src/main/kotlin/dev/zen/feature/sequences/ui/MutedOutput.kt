package dev.zen.feature.sequences.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.zen.core.audio.BellPlayer
import dev.zen.core.common.AudioOutput
import dev.zen.core.datastore.SettingsRepository
import dev.zen.feature.sequences.R
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/** The output bells are set to play on, while its stream is at volume 0; `null` while it is audible. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun mutedBellOutput(settings: SettingsRepository, bellPlayer: BellPlayer): Flow<AudioOutput?> = settings.settings
    .map { it.audioOutput }
    .distinctUntilChanged()
    .flatMapLatest { output -> bellPlayer.outputMuted(output).map { muted -> output.takeIf { muted } } }

@StringRes
internal fun AudioOutput.bellStreamName(): Int = when (this) {
    AudioOutput.ALARM -> R.string.bell_output_alarm
    AudioOutput.MEDIA -> R.string.bell_output_media
}

/** Lit screens: bells would be silent. Where it shows, the volume keys are pointed at [output]'s stream. */
@Composable
internal fun MutedOutputWarning(output: AudioOutput, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().testTag("muted_output_warning"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(
            stringResource(R.string.bell_output_muted, stringResource(output.bellStreamName())),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}
