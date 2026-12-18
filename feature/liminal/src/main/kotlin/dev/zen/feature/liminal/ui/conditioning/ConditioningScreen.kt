package dev.zen.feature.liminal.ui.conditioning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.zen.core.common.DurationFormatter
import dev.zen.core.designsystem.component.ApertureSpec
import dev.zen.core.designsystem.component.HoldToConfirmButton
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.SessionAperture
import dev.zen.core.designsystem.component.practiceDigits
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.ui.night.NightScreenModel
import dev.zen.feature.liminal.ui.night.QuietAction

/**
 * 3-minute bedtime totem conditioning (plan 0002 §4.3.1): the listener lies still, eyes shut, while
 * four totems rise at the awake level. Not a tap target (a bookmark here would mean nothing); at
 * lights-out the night screen takes over by itself.
 */
@Composable
fun ConditioningContent(
    model: NightScreenModel,
    onEnd: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onQuiet: (Boolean) -> Unit = {},
) {
    val dim = ZenTheme.colors.veilContent
    Column(
        modifier =
        modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .testTag("conditioning_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.conditioning_title),
                style = PracticeHeading,
                color = dim,
            )
            Text(
                text = stringResource(R.string.conditioning_guidance),
                style = MaterialTheme.typography.bodyMedium,
                color = dim,
                textAlign = TextAlign.Center,
            )
        }
        SessionAperture(
            spec = ApertureSpec.Timed(progress = model.conditioningProgress, waveElevation = null),
            dimmed = true,
            modifier =
            Modifier
                .weight(1f, fill = false)
                .padding(vertical = 16.dp)
                .widthIn(max = 220.dp)
                .aspectRatio(1f, matchHeightConstraintsFirst = true),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = DurationFormatter.formatCountdown(model.conditioningRemainingMs),
                    style = ZenTheme.typographyTokens.timerMedium.practiceDigits(),
                    color = dim,
                    modifier = Modifier.testTag("conditioning_countdown"),
                )
                Text(
                    text = stringResource(R.string.conditioning_pulses, model.conditioningPulsesPlayed, model.conditioningPulseCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = dim,
                    modifier = Modifier.testTag("conditioning_pulses").semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.conditioning_lights_out),
                style = MaterialTheme.typography.bodySmall,
                color = dim,
                textAlign = TextAlign.Center,
            )
            QuietAction(model, onQuiet)
            HoldToConfirmButton(
                shape = RoundedCornerShape(50),
                label = stringResource(R.string.night_hold_end),
                onConfirm = onEnd,
                onHoldStart = onHoldStart,
                onHoldCancel = onHoldCancel,
                containerColor = Color.Black,
                contentColor = dim,
                progressColor = dim,
                modifier = Modifier.fillMaxWidth().testTag("conditioning_end"),
            )
        }
    }
}
