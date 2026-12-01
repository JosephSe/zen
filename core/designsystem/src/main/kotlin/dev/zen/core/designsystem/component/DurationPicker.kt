package dev.zen.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zen.core.common.DurationFormatter
import dev.zen.core.designsystem.R
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DurationPicker(
    duration: Duration,
    onDurationChange: (Duration) -> Unit,
    modifier: Modifier = Modifier,
    minDuration: Duration = Duration.ZERO,
    maxDuration: Duration = 4.hours,
    showHours: Boolean = true,
    showSeconds: Boolean = true,
    quickPresets: List<Duration> = emptyList(),
) {
    val clamped = duration.coerceIn(minDuration, maxDuration)
    val totalSeconds = clamped.inWholeSeconds
    val hours = (totalSeconds / 3_600L).toInt()
    val minutes = ((totalSeconds % 3_600L) / 60L).toInt()
    val seconds = (totalSeconds % 60L).toInt()

    // A step that would cross a bound stops on it, so the bound itself is always reachable.
    fun updateBy(delta: Duration) {
        onDurationChange((clamped + delta).coerceIn(minDuration, maxDuration))
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showHours) {
                DurationUnitColumn(
                    label = stringResource(R.string.duration_unit_hours),
                    spokenUnit = stringResource(R.string.duration_unit_hours_spoken),
                    value = hours,
                    onIncrement = { updateBy(1.hours) },
                    onDecrement = { updateBy((-1).hours) },
                    canIncrement = clamped < maxDuration,
                    canDecrement = clamped > minDuration,
                )
            }

            DurationUnitColumn(
                label = stringResource(R.string.duration_unit_min),
                spokenUnit = stringResource(R.string.duration_unit_min_spoken),
                value = if (showHours) minutes else (totalSeconds / 60L).toInt(),
                onIncrement = { updateBy(1.minutes) },
                onDecrement = { updateBy((-1).minutes) },
                canIncrement = clamped < maxDuration,
                canDecrement = clamped > minDuration,
            )

            if (showSeconds) {
                DurationUnitColumn(
                    label = stringResource(R.string.duration_unit_sec),
                    spokenUnit = stringResource(R.string.duration_unit_sec_spoken),
                    value = seconds,
                    onIncrement = { updateBy(5.seconds) },
                    onDecrement = { updateBy((-5).seconds) },
                    canIncrement = clamped < maxDuration,
                    canDecrement = clamped > minDuration,
                )
            }
        }

        if (quickPresets.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickPresets.forEach { preset ->
                    val presetClamped = preset.coerceIn(minDuration, maxDuration)
                    FilterChip(
                        selected = clamped == presetClamped,
                        onClick = { onDurationChange(presetClamped) },
                        modifier = Modifier.zenMinTouchTarget(),
                        label = {
                            Text(text = DurationFormatter.formatCompactMinutes(presetClamped))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DurationUnitColumn(
    label: String,
    spokenUnit: String,
    value: Int,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    canIncrement: Boolean,
    canDecrement: Boolean,
) {
    val increaseLabel = stringResource(R.string.duration_increase, spokenUnit)
    val decreaseLabel = stringResource(R.string.duration_decrease, spokenUnit)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconButton(
            onClick = onIncrement,
            enabled = canIncrement,
            modifier =
            Modifier
                .zenMinTouchTarget()
                .semantics { contentDescription = increaseLabel },
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
            )
        }
        Text(
            text = value.toString().padStart(2, '0'),
            style = ZenTheme.typographyTokens.timerMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Each step is announced (politely) without moving TalkBack's focus off the button.
            modifier =
            Modifier
                .padding(vertical = 2.dp)
                .semantics {
                    contentDescription = "$value $spokenUnit"
                    liveRegion = LiveRegionMode.Polite
                },
        )
        IconButton(
            onClick = onDecrement,
            enabled = canDecrement,
            modifier =
            Modifier
                .zenMinTouchTarget()
                .semantics { contentDescription = decreaseLabel },
        ) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = null,
            )
        }
    }
}
