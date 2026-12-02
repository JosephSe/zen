package dev.zen.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.theme.ZenTheme

@Composable
fun TimerRing(
    progress: Float,
    modifier: Modifier = Modifier,
    outerProgress: Float? = null,
    breathing: Boolean = false,
    dimmed: Boolean = false,
    trackColor: Color = ZenTheme.colors.ringTrack,
    progressColor: Color = ZenTheme.colors.ringStageProgress,
    outerProgressColor: Color = ZenTheme.colors.ringSequenceProgress,
    strokeWidth: Dp = 10.dp,
    outerStrokeWidth: Dp = 4.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val clampedOuter = outerProgress?.coerceIn(0f, 1f)
    val glowColor = ZenTheme.colors.ringBreathingGlow

    val breathAlpha =
        if (breathing) {
            val transition = rememberInfiniteTransition(label = "timerRingBreath")
            val animated by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 0.75f,
                animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 4_000, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "timerRingBreathAlpha",
            )
            animated
        } else {
            0f
        }

    val dimMultiplier = if (dimmed) 0.45f else 1f

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val outerStrokePx = outerStrokeWidth.toPx()
            val innerStrokePx = strokeWidth.toPx()
            val outerInset = outerStrokePx / 2f
            val innerInset =
                if (clampedOuter != null) {
                    outerStrokePx + innerStrokePx
                } else {
                    innerStrokePx / 2f
                }

            if (clampedOuter != null) {
                val outerDiameter = (size.minDimension - outerInset * 2f).coerceAtLeast(1f)
                val outerTopLeft =
                    Offset(
                        x = (size.width - outerDiameter) / 2f,
                        y = (size.height - outerDiameter) / 2f,
                    )
                val outerSize = Size(outerDiameter, outerDiameter)
                drawArc(
                    color = trackColor.copy(alpha = trackColor.alpha * 0.6f * dimMultiplier),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = outerSize,
                    style = Stroke(width = outerStrokePx, cap = StrokeCap.Round),
                )
                if (clampedOuter > 0f) {
                    drawArc(
                        color = outerProgressColor.copy(alpha = outerProgressColor.alpha * dimMultiplier),
                        startAngle = -90f,
                        sweepAngle = 360f * clampedOuter,
                        useCenter = false,
                        topLeft = outerTopLeft,
                        size = outerSize,
                        style = Stroke(width = outerStrokePx, cap = StrokeCap.Round),
                    )
                }
            }

            val innerDiameter = (size.minDimension - innerInset * 2f).coerceAtLeast(1f)
            val innerTopLeft =
                Offset(
                    x = (size.width - innerDiameter) / 2f,
                    y = (size.height - innerDiameter) / 2f,
                )
            val innerSize = Size(innerDiameter, innerDiameter)

            if (breathing && breathAlpha > 0f) {
                drawArc(
                    color = glowColor.copy(alpha = breathAlpha * 0.45f * dimMultiplier),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerSize,
                    style = Stroke(width = innerStrokePx * 1.8f, cap = StrokeCap.Round),
                )
            }

            drawArc(
                color = trackColor.copy(alpha = trackColor.alpha * dimMultiplier),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = innerStrokePx, cap = StrokeCap.Round),
            )

            if (clampedProgress > 0f) {
                drawArc(
                    color = progressColor.copy(alpha = progressColor.alpha * dimMultiplier),
                    startAngle = -90f,
                    sweepAngle = 360f * clampedProgress,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerSize,
                    style = Stroke(width = innerStrokePx, cap = StrokeCap.Round),
                )
            }

            // Subtle 12-hour instrument calibration ticks inside the dial ring
            val tickOuterR = innerDiameter / 2f - innerStrokePx * 0.9f
            val tickInnerMajorR = tickOuterR - 6.dp.toPx()
            val tickInnerMinorR = tickOuterR - 3.dp.toPx()
            val cx = size.width / 2f
            val cy = size.height / 2f
            if (tickInnerMajorR > 0f) {
                val tickStroke = 1.dp.toPx()
                val tickColor = trackColor.copy(alpha = 0.7f * dimMultiplier)
                for (i in 0 until 12) {
                    val angleRad = Math.toRadians(i * 30.0 - 90.0)
                    val innerR = if (i % 3 == 0) tickInnerMajorR else tickInnerMinorR
                    val cos = kotlin.math.cos(angleRad).toFloat()
                    val sin = kotlin.math.sin(angleRad).toFloat()
                    drawLine(
                        color = tickColor,
                        start = Offset(cx + cos * innerR, cy + sin * innerR),
                        end = Offset(cx + cos * tickOuterR, cy + sin * tickOuterR),
                        strokeWidth = tickStroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        content()
    }
}
