package dev.zen.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zen.core.common.PranicWaveMath
import dev.zen.core.common.PranicWaveTiming
import dev.zen.core.common.WavePhase
import dev.zen.core.designsystem.theme.ZenTheme
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong

/**
 * Pure geometry and boundary quantization helpers for [WaveSculptor] (plan 0004 §3.5, U2.3).
 */
object WaveSculptorMath {
    const val INTERNAL_QUANTIZATION_MS = 100L
    const val VISIBLE_STEP_MS = 500L
    const val LOW_HZ_LABEL = "144 Hz"
    const val HIGH_HZ_LABEL = "216 Hz"

    fun quantize(ms: Long, stepMs: Long = VISIBLE_STEP_MS): Long = ((ms.toDouble() / stepMs).roundToLong() * stepMs).coerceAtLeast(0L)

    /**
     * Adjusts inhale and exhale together while preserving the prior inhale/exhale ratio when
     * `linkRatio` is enabled; holds are never inferred or altered.
     */
    fun applyInhaleChange(
        current: PranicWaveTiming,
        newInhaleMs: Long,
        linkRatio: Boolean,
        minBreathMs: Long = 2_000L,
        maxBreathMs: Long = 30_000L,
    ): PranicWaveTiming {
        val clampedInhale = quantize(newInhaleMs).coerceIn(minBreathMs, maxBreathMs)
        if (!linkRatio || current.inhaleMs <= 0L) {
            return current.copy(inhaleMs = clampedInhale)
        }
        val ratio = current.exhaleMs.toDouble() / current.inhaleMs.toDouble()
        val scaledExhale = quantize((clampedInhale * ratio).roundToLong()).coerceIn(minBreathMs, maxBreathMs)
        return current.copy(inhaleMs = clampedInhale, exhaleMs = scaledExhale)
    }

    fun applyExhaleChange(
        current: PranicWaveTiming,
        newExhaleMs: Long,
        linkRatio: Boolean,
        minBreathMs: Long = 2_000L,
        maxBreathMs: Long = 30_000L,
    ): PranicWaveTiming {
        val clampedExhale = quantize(newExhaleMs).coerceIn(minBreathMs, maxBreathMs)
        if (!linkRatio || current.exhaleMs <= 0L) {
            return current.copy(exhaleMs = clampedExhale)
        }
        val ratio = current.inhaleMs.toDouble() / current.exhaleMs.toDouble()
        val scaledInhale = quantize((clampedExhale * ratio).roundToLong()).coerceIn(minBreathMs, maxBreathMs)
        return current.copy(inhaleMs = scaledInhale, exhaleMs = clampedExhale)
    }

    /** Normalized vertical elevation (`0f` = 144 Hz, `1f` = 216 Hz) at [waveElapsedMs] into [timing]. */
    fun elevationAt(timing: PranicWaveTiming, waveElapsedMs: Long): Float {
        val pos = PranicWaveMath.positionAt(timing, waveElapsedMs)
        val progress =
            if (pos.phaseDurationMs <= 0L) 1.0 else (pos.phaseElapsedMs.toDouble() / pos.phaseDurationMs.toDouble()).coerceIn(0.0, 1.0)
        val ease = 0.5 - 0.5 * cos(PI * progress)
        return when (pos.phase) {
            WavePhase.INHALE -> ease.toFloat()
            WavePhase.CROWN_HOLD -> 1f
            WavePhase.EXHALE -> (1.0 - ease).toFloat()
            WavePhase.ROOT_HOLD -> 0f
        }
    }
}

/**
 * Single-cycle horizontal breath pitch/time sculptor (plan 0004 §3.5, §6.3, U2.3).
 *
 * - Vertical ordinate is explicitly synthesis pitch (`144–216 Hz`), never an anatomical claim.
 * - Four movable time boundaries (`inhale`, `poise`, `exhale`, `rest`), each with a `48 dp` hit
 *   target, quantized to `0.5 s` edit steps (`100 ms` internal quantization).
 * - Optional ghost trace previews the Evolution cap (`maxScaleFactor`), never forecasting the body.
 * - Optional [previewElapsedMs] draws a live phase cursor from [PranicWaveMath].
 * - At `200%` font scale, the canvas becomes purely decorative so the accessible numeric controls
 *   remain the primary editing surface without horizontal scrolling.
 */
@Composable
fun WaveSculptorCanvas(
    timing: PranicWaveTiming,
    linkInhaleExhale: Boolean,
    onTimingChange: (PranicWaveTiming) -> Unit,
    modifier: Modifier = Modifier,
    showEvolutionGhost: Boolean = false,
    previewElapsedMs: Long? = null,
    minBreathMs: Long = 2_000L,
    maxBreathMs: Long = 30_000L,
    minHoldMs: Long = 0L,
    maxHoldMs: Long = 15_000L,
) {
    val largeFont = isLargeFontScale()
    val surface = MaterialTheme.colorScheme.background
    val accent = if (surface == Color(0xFFF6F3EB)) Color(0xFFBE4926) else MaterialTheme.colorScheme.primary
    val hairline = ZenTheme.colors.hairline
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val currentTiming by rememberUpdatedState(timing)
    val currentLink by rememberUpdatedState(linkInhaleExhale)
    val currentOnChange by rememberUpdatedState(onTimingChange)

    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 24.dp.toPx() } // 48 dp total hit area per boundary
    var canvasWidthPx by remember { mutableIntStateOf(1) }
    var activeHandle by remember { mutableStateOf<Int?>(null) }

    val baseCycleMs = timing.baseCycleMs.coerceAtLeast(1_000L)
    val ghostCycleMs =
        if (showEvolutionGhost && timing.lengtheningPctPerSixCycles > 0f && timing.maxScaleFactor > 1f) {
            (baseCycleMs * timing.maxScaleFactor).roundToLong().coerceAtLeast(baseCycleMs)
        } else {
            baseCycleMs
        }
    val spanMs = maxOf(baseCycleMs, ghostCycleMs).coerceAtLeast(1_000L)

    val summaryDesc =
        "Synthesis pitch curve 144 to 216 Hz: inhale ${formatSec(timing.inhaleMs)}, " +
            "crown poise ${formatSec(timing.crownHoldMs)}, exhale ${formatSec(timing.exhaleMs)}, " +
            "base rest ${formatSec(timing.rootHoldMs)}"

    Column(
        modifier =
        modifier
            .fillMaxWidth()
            .then(
                if (largeFont) {
                    Modifier
                } else {
                    Modifier.semantics { contentDescription = summaryDesc }
                },
            )
            .testTag("wave_sculptor_canvas"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "One cycle · ${formatSec(baseCycleMs)}",
                style = PracticeHeading,
                color = labelColor,
            )
            if (!largeFont) {
                Text(
                    text = "144–216 Hz",
                    style = ZenTheme.typographyTokens.instrumentLabel,
                    color = labelColor,
                )
            }
        }
        if (largeFont) {
            Text(WaveSculptorMath.HIGH_HZ_LABEL, style = MaterialTheme.typography.bodyMedium, color = labelColor)
        }

        Box(
            modifier =
            Modifier
                .fillMaxWidth()
                .height(146.dp)
                .onSizeChanged { canvasWidthPx = it.width.coerceAtLeast(1) }
                .then(
                    if (largeFont) {
                        Modifier
                    } else {
                        Modifier.pointerInput(spanMs, hitRadiusPx) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    val t = currentTiming
                                    val padX = 16.dp.toPx()
                                    val usableW = (canvasWidthPx - padX * 2f).coerceAtLeast(1f)
                                    val boundaries =
                                        listOf(
                                            t.inhaleMs,
                                            t.inhaleMs + t.crownHoldMs,
                                            t.inhaleMs + t.crownHoldMs + t.exhaleMs,
                                            t.baseCycleMs,
                                        ).map { padX + (it.toFloat() / spanMs.toFloat()) * usableW }
                                    val nearestIndex =
                                        boundaries.indices.minByOrNull { abs(boundaries[it] - startOffset.x) }
                                    activeHandle =
                                        if (nearestIndex != null && abs(boundaries[nearestIndex] - startOffset.x) <= hitRadiusPx) {
                                            nearestIndex
                                        } else {
                                            null
                                        }
                                },
                                onDragEnd = { activeHandle = null },
                                onDragCancel = { activeHandle = null },
                                onDrag = { change, _ ->
                                    val handle = activeHandle ?: return@detectDragGestures
                                    change.consume()
                                    val t = currentTiming
                                    val padX = 16.dp.toPx()
                                    val usableW = (canvasWidthPx - padX * 2f).coerceAtLeast(1f)
                                    val pointerMs = (((change.position.x - padX) / usableW) * spanMs.toFloat()).roundToLong()
                                    val updated =
                                        when (handle) {
                                            0 -> WaveSculptorMath.applyInhaleChange(t, pointerMs, currentLink, minBreathMs, maxBreathMs)

                                            1 -> {
                                                val holdMs =
                                                    WaveSculptorMath.quantize(pointerMs - t.inhaleMs)
                                                        .coerceIn(minHoldMs, maxHoldMs)
                                                t.copy(crownHoldMs = holdMs)
                                            }

                                            2 -> {
                                                val exhaleMs = pointerMs - t.inhaleMs - t.crownHoldMs
                                                WaveSculptorMath.applyExhaleChange(t, exhaleMs, currentLink, minBreathMs, maxBreathMs)
                                            }

                                            3 -> {
                                                val restMs =
                                                    WaveSculptorMath.quantize(pointerMs - t.inhaleMs - t.crownHoldMs - t.exhaleMs)
                                                        .coerceIn(minHoldMs, maxHoldMs)
                                                t.copy(rootHoldMs = restMs)
                                            }

                                            else -> t
                                        }
                                    if (updated != t) currentOnChange(updated)
                                },
                            )
                        }
                    },
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize().then(if (largeFont) Modifier.clearAndSetSemantics {} else Modifier)) {
                val padX = 16.dp.toPx()
                val topY = 14.dp.toPx()
                val bottomY = (size.height - 14.dp.toPx()).coerceAtLeast(topY + 1f)
                val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                val strokePx = 2.dp.toPx()

                fun xForMs(ms: Long): Float = padX + (ms.toFloat() / spanMs.toFloat()).coerceIn(0f, 1f) * usableW
                fun yForElevation(e: Float): Float = bottomY - e.coerceIn(0f, 1f) * (bottomY - topY)

                // Top (216 Hz) and bottom (144 Hz) 1 px reference axes
                drawLine(color = hairline, start = Offset(padX, topY), end = Offset(size.width - padX, topY), strokeWidth = 1f)
                drawLine(color = hairline, start = Offset(padX, bottomY), end = Offset(size.width - padX, bottomY), strokeWidth = 1f)

                // Optional Evolution cap ghost trace
                if (showEvolutionGhost && ghostCycleMs > baseCycleMs) {
                    val scale = timing.maxScaleFactor.toDouble()
                    val ghostTiming =
                        PranicWaveTiming(
                            inhaleMs = (timing.inhaleMs * scale).roundToLong(),
                            crownHoldMs = (timing.crownHoldMs * scale).roundToLong(),
                            exhaleMs = (timing.exhaleMs * scale).roundToLong(),
                            rootHoldMs = (timing.rootHoldMs * scale).roundToLong(),
                            lengtheningPctPerSixCycles = 0f,
                            maxScaleFactor = 1f,
                        )
                    val ghostPath = buildCyclePath(ghostTiming, ::xForMs, ::yForElevation)
                    drawPath(
                        path = ghostPath,
                        color = hairline,
                        style =
                        Stroke(
                            width = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
                        ),
                    )
                }

                // Active single-cycle pitch curve
                val activePath = buildCyclePath(timing.copy(lengtheningPctPerSixCycles = 0f, maxScaleFactor = 1f), ::xForMs, ::yForElevation)
                drawPath(
                    path = activePath,
                    color = accent,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )

                val shade = Path().apply {
                    addPath(activePath)
                    lineTo(xForMs(baseCycleMs), bottomY)
                    lineTo(padX, bottomY)
                    close()
                }
                drawPath(
                    path = shade,
                    brush = Brush.verticalGradient(
                        colors = listOf(accent.copy(alpha = .16f), accent.copy(alpha = 0f)),
                        startY = topY,
                        endY = bottomY,
                    ),
                )
                // A second ruler ends at the displayed cycle or its optional cap.
                val stepMs = if (spanMs > 30_000L) 5_000L else 1_000L
                for (ms in 0L..spanMs step stepMs) {
                    val x = xForMs(ms)
                    val tick = if (ms % (stepMs * 5) == 0L) 8.dp else 4.dp
                    drawLine(hairline, Offset(x, bottomY), Offset(x, bottomY + tick.toPx()), 1.dp.toPx())
                }

                // Four boundary markers
                val boundaries =
                    listOf(
                        timing.inhaleMs to 1f,
                        (timing.inhaleMs + timing.crownHoldMs) to 1f,
                        (timing.inhaleMs + timing.crownHoldMs + timing.exhaleMs) to 0f,
                        timing.baseCycleMs to 0f,
                    )
                boundaries.forEachIndexed { idx, (ms, elev) ->
                    val bx = xForMs(ms)
                    val by = yForElevation(elev)
                    val selected = activeHandle == idx
                    val point = Offset(bx, by)
                    if (selected) drawCircle(accent.copy(alpha = .18f), 14.dp.toPx(), point)
                    drawCircle(accent, 6.dp.toPx(), point)
                    if (!selected) drawCircle(surface, 3.5.dp.toPx(), point)
                }

                // Phase-linked live audition cursor
                previewElapsedMs?.let { elapsed ->
                    val cyclePosMs = elapsed.coerceIn(0L, baseCycleMs)
                    val px = xForMs(cyclePosMs)
                    val py = yForElevation(WaveSculptorMath.elevationAt(timing.copy(lengtheningPctPerSixCycles = 0f, maxScaleFactor = 1f), cyclePosMs))
                    drawLine(
                        color = accent.copy(alpha = 0.6f),
                        start = Offset(px, topY),
                        end = Offset(px, bottomY),
                        strokeWidth = 1f,
                    )
                    drawCircle(
                        color = accent,
                        radius = 5.dp.toPx(),
                        center = Offset(px, py),
                    )
                }
            }
        }

        val phases = listOf(
            "Inhale" to timing.inhaleMs,
            "Poise" to timing.crownHoldMs,
            "Exhale" to timing.exhaleMs,
            "Rest" to timing.rootHoldMs,
        )
        if (largeFont) {
            Text(WaveSculptorMath.LOW_HZ_LABEL, style = MaterialTheme.typography.bodyMedium, color = labelColor)
            Text(summaryDesc, style = MaterialTheme.typography.bodyMedium, color = labelColor)
        } else {
            Row(Modifier.fillMaxWidth()) {
                phases.forEach { (label, ms) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = labelColor)
                        Text(formatSec(ms), style = MaterialTheme.typography.titleMedium, color = labelColor)
                    }
                }
            }
        }
    }
}

private fun buildCyclePath(
    timing: PranicWaveTiming,
    xForMs: (Long) -> Float,
    yForElevation: (Float) -> Float,
): Path {
    val path = Path()
    val totalMs = timing.baseCycleMs.coerceAtLeast(1L)
    val samples = 64
    for (i in 0..samples) {
        val ms = (totalMs * i) / samples
        val x = xForMs(ms)
        val y = yForElevation(WaveSculptorMath.elevationAt(timing, ms))
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    return path
}

private fun formatSec(ms: Long): String = String.format(Locale.ROOT, "%.1f s", ms / 1_000.0)
