package dev.zen.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.theme.ZenTheme
import kotlin.math.cos
import kotlin.math.sin

/**
 * Stage-honest visual aperture for active sits (plan 0004 §3.4, U2.2).
 *
 * Replaces the concentric dual-progress [TimerRing] and its independent 4-second decorative breath
 * animation with four honest geometries:
 * - [Timed]: one 120° arc, 2 dp stroke, optional monotonic wave phase marker. No outer ring or ticks.
 * - [Count]: one bead notch on a quiet baseline (never 108 dots or a fabricated duration circle).
 * - [OpenHorizon]: an open-ended horizontal line with a single minimum-time notch.
 * - [Repeat]: a clean horizontal phase notch beneath the two-line step + round readout.
 */
@Immutable
sealed interface ApertureSpec {
    @Immutable
    data class Timed(
        val progress: Float,
        /** Normalized `0..1` position within the active Pranic Wave glide (0 = root, 1 = crown), or `null`. */
        val waveElevation: Float? = null,
    ) : ApertureSpec

    @Immutable
    data class Count(
        val current: Int,
        val target: Int,
        val waveElevation: Float? = null,
    ) : ApertureSpec

    @Immutable
    data class OpenHorizon(
        val minimumProgress: Float,
        val horizonReached: Boolean,
    ) : ApertureSpec

    @Immutable
    data class Repeat(
        val stepProgress: Float,
        val isBreak: Boolean = false,
    ) : ApertureSpec
}

@Composable
fun SessionAperture(
    spec: ApertureSpec,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    trackColor: Color = ZenTheme.colors.hairline,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val dimAlpha = if (dimmed) 0.45f else 1f
    val activeTrack = trackColor.copy(alpha = trackColor.alpha * dimAlpha)
    val activeAccent = accentColor.copy(alpha = accentColor.alpha * dimAlpha)

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize().clearAndSetSemantics {}) {
            val strokePx = 2.dp.toPx()
            when (spec) {
                is ApertureSpec.Timed -> {
                    // Single 120° top arc (210° → 330°), 2 dp stroke; no outer ring and no decorative ticks.
                    val inset = strokePx * 2f
                    val diameter = (size.minDimension - inset * 2f).coerceAtLeast(1f)
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    val arcSize = Size(diameter, diameter)
                    val startAngle = 210f
                    val totalSweep = 120f

                    drawArc(
                        color = activeTrack,
                        startAngle = startAngle,
                        sweepAngle = totalSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                    val clamped = spec.progress.coerceIn(0f, 1f)
                    if (clamped > 0f) {
                        drawArc(
                            color = activeAccent,
                            startAngle = startAngle,
                            sweepAngle = totalSweep * clamped,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }

                    // Single shared monotonic wave phase indicator when Pranic Wave is active.
                    spec.waveElevation?.let { elevation ->
                        val angleDeg = startAngle + totalSweep * elevation.coerceIn(0f, 1f)
                        val rad = Math.toRadians(angleDeg.toDouble())
                        val radius = diameter / 2f
                        val cx = size.width / 2f + cos(rad).toFloat() * radius
                        val cy = size.height / 2f + sin(rad).toFloat() * radius
                        drawCircle(
                            color = activeAccent,
                            radius = 4.dp.toPx(),
                            center = Offset(cx, cy),
                        )
                    }
                }

                is ApertureSpec.Count -> {
                    // One bead notch on a quiet baseline near the bottom of the aperture.
                    val y = size.height * 0.80f
                    val pad = size.width * 0.14f
                    val startX = pad
                    val endX = (size.width - pad).coerceAtLeast(startX + 1f)
                    val ratio =
                        if (spec.target <= 0) 0f else (spec.current.toFloat() / spec.target.toFloat()).coerceIn(0f, 1f)
                    val notchX = startX + (endX - startX) * ratio

                    drawLine(
                        color = activeTrack,
                        start = Offset(startX, y),
                        end = Offset(endX, y),
                        strokeWidth = 1f,
                    )
                    drawLine(
                        color = activeAccent,
                        start = Offset(notchX, y - 6.dp.toPx()),
                        end = Offset(notchX, y + 6.dp.toPx()),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = activeAccent,
                        radius = 3.5.dp.toPx(),
                        center = Offset(notchX, y),
                    )

                    spec.waveElevation?.let { elevation ->
                        val waveY = size.height * 0.18f
                        val waveX = startX + (endX - startX) * elevation.coerceIn(0f, 1f)
                        drawLine(
                            color = activeTrack,
                            start = Offset(startX, waveY),
                            end = Offset(endX, waveY),
                            strokeWidth = 1f,
                        )
                        drawCircle(
                            color = activeAccent,
                            radius = 3.5.dp.toPx(),
                            center = Offset(waveX, waveY),
                        )
                    }
                }

                is ApertureSpec.OpenHorizon -> {
                    // Horizontal line with an open end (dashed right tail) and a minimum-time notch.
                    val y = size.height * 0.80f
                    val pad = size.width * 0.10f
                    val startX = pad
                    val notchX = size.width * 0.58f
                    val endX = (size.width - pad).coerceAtLeast(notchX + 8.dp.toPx())
                    val progressX = startX + (notchX - startX) * spec.minimumProgress.coerceIn(0f, 1f)

                    drawLine(
                        color = activeTrack,
                        start = Offset(startX, y),
                        end = Offset(notchX, y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = activeAccent,
                        start = Offset(startX, y),
                        end = Offset(progressX, y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    // Minimum-time notch
                    drawLine(
                        color = if (spec.horizonReached) activeAccent else activeTrack,
                        start = Offset(notchX, y - 6.dp.toPx()),
                        end = Offset(notchX, y + 6.dp.toPx()),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    // Open-ended horizon tail (never closes into a circle)
                    drawLine(
                        color = if (spec.horizonReached) activeAccent else activeTrack,
                        start = Offset(notchX + 4.dp.toPx(), y),
                        end = Offset(endX, y),
                        strokeWidth = strokePx,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
                    )
                }

                is ApertureSpec.Repeat -> {
                    // Subtle phase notch on a single 1 px baseline beneath the two-line step/round text.
                    val y = size.height * 0.80f
                    val pad = size.width * 0.16f
                    val startX = pad
                    val endX = (size.width - pad).coerceAtLeast(startX + 1f)
                    val notchX = startX + (endX - startX) * spec.stepProgress.coerceIn(0f, 1f)

                    drawLine(
                        color = activeTrack,
                        start = Offset(startX, y),
                        end = Offset(endX, y),
                        strokeWidth = 1f,
                    )
                    drawLine(
                        color = activeAccent,
                        start = Offset(startX, y),
                        end = Offset(notchX, y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = activeAccent,
                        start = Offset(notchX, y - 5.dp.toPx()),
                        end = Offset(notchX, y + 5.dp.toPx()),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        content()
    }
}
