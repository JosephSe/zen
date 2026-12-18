package dev.zen.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.R
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Skip / End without a dialog: confirms after [holdDuration] of continuous press, cancels on release.
 *
 * The hold is timed from frame timestamps (real time), never by an animation: Compose scales
 * animations by the system animation speed, so a tween-timed hold confirmed after 0.75 s at 0.5×
 * and on touch with *Remove animations*.
 */
@Composable
fun HoldToConfirmButton(
    label: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    holdDuration: Duration = 1500.milliseconds,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    progressColor: Color = MaterialTheme.colorScheme.primary,
    shape: RoundedCornerShape = RoundedCornerShape(8.dp),
    onHoldStart: () -> Unit = {},
    onHoldCancel: () -> Unit = {},
) {
    val holdDurationMs = holdDuration.inWholeMilliseconds.coerceAtLeast(100L).toInt()
    var progress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val currentOnConfirm by rememberUpdatedState(onConfirm)
    val currentOnHoldStart by rememberUpdatedState(onHoldStart)
    val currentOnHoldCancel by rememberUpdatedState(onHoldCancel)
    val currentEnabled by rememberUpdatedState(enabled)

    val effectiveContainer =
        if (enabled) containerColor else containerColor.copy(alpha = 0.45f)
    val effectiveContent =
        if (enabled) contentColor else contentColor.copy(alpha = 0.45f)

    val holding = progress > 0f
    val holdSecondsText = String.format(LocalConfiguration.current.locales[0], "%.1f", holdDurationMs / 1000f)
    val idleState = stringResource(R.string.hold_to_confirm_state_idle, holdSecondsText)
    val holdingState = stringResource(R.string.hold_to_confirm_state_holding)

    Box(
        modifier =
        modifier
            .zenMinTouchTarget()
            .clip(shape)
            .background(effectiveContainer)
            .border(
                width = 1.dp,
                color = if (holding) progressColor else effectiveContent.copy(alpha = 0.25f),
                shape = shape,
            )
            .semantics(mergeDescendants = true) {
                role = Role.Button
                // One state change per hold (not per frame), so TalkBack never chatters mid-sit.
                stateDescription = if (holding) holdingState else idleState
                if (enabled) {
                    // TalkBack's double-tap-and-hold maps to the long-click action: an equally
                    // deliberate gesture, so it confirms directly instead of simulating the 1.5 s ramp.
                    onLongClick(label = label) {
                        currentOnConfirm()
                        true
                    }
                } else {
                    disabled()
                }
            }
            .pointerInput(enabled, holdDurationMs) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var confirmed = false
                    currentOnHoldStart()
                    val holdJob =
                        scope.launch {
                            progress = 0f
                            val startNanos = withFrameNanos { it }
                            while (progress < 1f) {
                                val elapsedMs = (withFrameNanos { it } - startNanos) / NANOS_PER_MILLI
                                // A frame already handed out can still resume a cancelled ramp once.
                                ensureActive()
                                progress = (elapsedMs.toFloat() / holdDurationMs).coerceAtMost(1f)
                            }
                            // Disabled while held (e.g. the stage ended under the finger): no confirm.
                            if (!currentEnabled) {
                                progress = 0f
                                return@launch
                            }
                            confirmed = true
                            currentOnConfirm()
                        }
                    // The ramp runs in the composition's scope, so it must be stopped however this
                    // gesture ends, including when `enabled` changes and restarts the gesture handler.
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        holdJob.cancel()
                        if (!confirmed) currentOnHoldCancel()
                        progress = 0f
                    }
                }
            }
            .padding(horizontal = if (isLargeFontScale()) 8.dp else 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Canvas(modifier = Modifier.size(18.dp)) {
                val strokeWidthPx = 2.5.dp.toPx()
                drawArc(
                    color = effectiveContent.copy(alpha = 0.28f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
                )
                if (progress > 0f) {
                    drawArc(
                        color = progressColor,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = effectiveContent,
            )
        }
    }
}

private const val NANOS_PER_MILLI = 1_000_000L
