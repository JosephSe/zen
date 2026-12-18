package dev.zen.feature.liminal.ui.summary

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.NightTrace
import dev.zen.feature.liminal.domain.OutputKind
import dev.zen.feature.liminal.domain.SleepBandKind
import dev.zen.feature.liminal.domain.TraceFact
import dev.zen.feature.liminal.domain.nearestFactIndex
import kotlin.math.abs

private const val PAN_SLOP_DP = 12f
private const val CURSOR_SLOP_DP = 24f

/**
 * Previous, whole-night, and next windows.
 * A full window opens each half. A shorter window pans by half its span and keeps that span.
 */
internal fun traceWindow(
    fullStart: Long,
    fullEnd: Long,
    viewStart: Long,
    viewEnd: Long,
    step: Int,
): Pair<Long, Long> {
    if (step == 0 || fullEnd <= fullStart) return fullStart to fullEnd
    val fullSpan = fullEnd - fullStart
    val span = (viewEnd - viewStart).coerceIn(1L, fullSpan)
    val atFull = span >= fullSpan
    val width = if (atFull) (fullSpan / 2L).coerceAtLeast(1L) else span
    val shift = if (atFull) 0L else width / 2L
    val rawStart =
        when {
            step < 0 && atFull -> fullStart
            step < 0 -> viewStart - shift
            atFull -> fullStart + fullSpan / 2L
            else -> viewStart + shift
        }
    val maxStart = (fullEnd - width).coerceAtLeast(fullStart)
    val start = rawStart.coerceIn(fullStart, maxStart)
    return start to (start + width).coerceAtMost(fullEnd)
}

/**
 * Moves the visible span by [dxFraction] of its width.
 * Positive [dxFraction] follows a finger moving right, toward earlier time, and the span does not change.
 */
internal fun panWindow(
    fullStart: Long,
    fullEnd: Long,
    viewStart: Long,
    viewEnd: Long,
    dxFraction: Float,
): Pair<Long, Long> {
    val fullSpan = (fullEnd - fullStart).coerceAtLeast(1L)
    val span = (viewEnd - viewStart).coerceIn(1L, fullSpan)
    if (span >= fullSpan) return fullStart to fullEnd
    val shift = (dxFraction * span).toLong()
    val start = (viewStart - shift).coerceIn(fullStart, fullEnd - span)
    return start to (start + span)
}

/**
 * Four-track night trace (plan 0004 §3.7, U4.2).
 * Known stages are separate rows. Unknown is hatched, not filled as Light. Gaps are empty.
 * At large type the list is primary and the canvas is decorative.
 */
@Composable
internal fun NightTracePanel(
    trace: NightTrace,
    onChooseOrigin: (String) -> Unit,
    onCompare: () -> Unit,
    modifier: Modifier = Modifier,
    clock: (Long) -> String = { "" },
    sleepReadAtWall: Long? = null,
) {
    val fullStart = trace.windowStart
    val fullEnd = trace.windowEnd
    var viewStart by remember(fullStart, fullEnd) { mutableLongStateOf(fullStart) }
    var viewEnd by remember(fullStart, fullEnd) { mutableLongStateOf(fullEnd) }
    var selected by remember(trace.facts) { mutableStateOf<Int?>(null) }
    val largeFont = isLargeFontScale()
    val unknownLabel = stringResource(R.string.stage_unknown)
    val gapLabel = stringResource(R.string.trace_gap)

    Column(modifier = modifier.fillMaxWidth().testTag("summary_timeline"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (trace.sleep.needsChoice) {
            Text(
                text = stringResource(R.string.trace_choose_source),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            trace.sleep.origins.forEach { origin ->
                TextButton(
                    onClick = { onChooseOrigin(origin) },
                    modifier = Modifier.zenMinTouchTarget().testTag("trace_origin_$origin"),
                ) {
                    Text(origin)
                }
            }
        } else if (!trace.sleepRead) {
            Text(text = stringResource(R.string.trace_sleep_unread), style = MaterialTheme.typography.bodyMedium)
        } else if (trace.sleepBands.isEmpty()) {
            Text(text = stringResource(R.string.trace_sleep_empty), style = MaterialTheme.typography.bodyMedium)
        }
        SleepProvenance(trace, sleepReadAtWall, clock, sourceTag = "trace_source", readTag = "trace_read_at")
        if (trace.uncertainOutputs > 0) {
            Text(
                text = stringResource(R.string.trace_uncertain, trace.uncertainOutputs),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("trace_uncertain"),
            )
        }
        trace.facts.sortedBy { it.atWall }.forEach { fact ->
            val mark = when (fact) {
                is TraceFact.Output -> when (fact.kind) {
                    OutputKind.EMITTED -> "●"
                    OutputKind.DEFERRED, OutputKind.SKIPPED -> "○"
                    OutputKind.UNCERTAIN -> "◌"
                }

                is TraceFact.Recall -> if (fact.hasMemo) "◈" else "◆"

                else -> "·"
            }
            Text(
                "$mark  ${clock(fact.atWall)}",
                style = ZenTheme.typographyTokens.labelMono,
                modifier = Modifier.testTag("evidence_fact"),
            )
        }
        TraceCanvas(
            trace = trace,
            viewStart = viewStart,
            viewEnd = viewEnd,
            selectedIndex = selected,
            largeFont = largeFont,
            onSelect = { selected = it },
            onPan = { dxFraction ->
                val (start, end) = panWindow(fullStart, fullEnd, viewStart, viewEnd, dxFraction)
                viewStart = start
                viewEnd = end
            },
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(
                onClick = {
                    val (start, end) = traceWindow(fullStart, fullEnd, viewStart, viewEnd, step = -1)
                    viewStart = start
                    viewEnd = end
                },
                modifier = Modifier.zenMinTouchTarget().testTag("trace_previous"),
            ) { Text(stringResource(R.string.trace_previous)) }
            TextButton(
                onClick = {
                    viewStart = fullStart
                    viewEnd = fullEnd
                },
                modifier = Modifier.zenMinTouchTarget().testTag("trace_whole"),
            ) { Text(stringResource(R.string.trace_whole)) }
            TextButton(
                onClick = {
                    val (start, end) = traceWindow(fullStart, fullEnd, viewStart, viewEnd, step = 1)
                    viewStart = start
                    viewEnd = end
                },
                modifier = Modifier.zenMinTouchTarget().testTag("trace_next"),
            ) { Text(stringResource(R.string.trace_next)) }
        }
        selected?.let { index -> trace.facts.getOrNull(index) }?.let { fact ->
            Text(
                text = timedFact(fact, clock, unknownLabel, gapLabel),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("trace_selected"),
            )
        }
        trace.facts.forEachIndexed { index, fact ->
            TextButton(
                onClick = { selected = index },
                modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("trace_fact_$index"),
            ) {
                Text(timedFact(fact, clock, unknownLabel, gapLabel))
            }
        }
        TextButton(
            onClick = onCompare,
            modifier = Modifier.zenMinTouchTarget().testTag("trace_compare"),
        ) {
            Text(stringResource(R.string.trace_compare))
        }
    }
}

@Composable
internal fun SleepProvenance(
    trace: NightTrace?,
    readAtWall: Long?,
    clock: (Long) -> String,
    sourceTag: String,
    readTag: String,
) {
    if (trace?.sleepRead != true || trace.sleep.needsChoice) return
    val source = trace.sleep.selectedOriginId?.takeIf { it.isNotBlank() }
    Text(
        text =
        if (source == null) {
            stringResource(R.string.trace_source_unlabeled)
        } else {
            stringResource(R.string.trace_source, source)
        },
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag(sourceTag),
    )
    val readAt = readAtWall?.let(clock)?.takeIf { it.isNotEmpty() } ?: return
    Text(
        text = stringResource(R.string.trace_read_at, readAt),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag(readTag),
    )
}

@Composable
private fun TraceCanvas(
    trace: NightTrace,
    viewStart: Long,
    viewEnd: Long,
    selectedIndex: Int?,
    largeFont: Boolean,
    onSelect: (Int?) -> Unit,
    onPan: (Float) -> Unit,
) {
    val practiceColor = MaterialTheme.colorScheme.primary
    val cueColor = MaterialTheme.colorScheme.onSurface
    val recallColor = MaterialTheme.colorScheme.secondary
    val unknownColor = MaterialTheme.colorScheme.outline
    val awake = ZenTheme.colors.hypnoAwake
    val rem = ZenTheme.colors.hypnoRem
    val light = ZenTheme.colors.hypnoLight
    val deep = ZenTheme.colors.hypnoDeep
    val input =
        if (largeFont) {
            Modifier.clearAndSetSemantics {}
        } else {
            Modifier.pointerInput(trace, viewStart, viewEnd) {
                val panSlop = PAN_SLOP_DP * density
                val cursorSlop = CURSOR_SLOP_DP * density
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val origin = down.position
                    var dragged = false
                    var previousX = origin.x
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) {
                            if (!dragged) {
                                onSelect(
                                    nearestFactIndex(
                                        trace.facts,
                                        origin.x,
                                        size.width.toFloat(),
                                        viewStart,
                                        viewEnd,
                                        cursorSlop,
                                    ),
                                )
                            }
                            break
                        }
                        val dx = change.position.x - origin.x
                        if (!dragged && abs(dx) >= panSlop) dragged = true
                        if (dragged && size.width > 0) {
                            val delta = change.position.x - previousX
                            previousX = change.position.x
                            onPan(delta / size.width)
                        }
                    }
                }
            }
        }
    Canvas(
        modifier =
        Modifier
            .fillMaxWidth()
            .height(200.dp)
            .then(input)
            .testTag("trace_canvas"),
    ) {
        val span = (viewEnd - viewStart).coerceAtLeast(1L).toFloat()

        fun xOf(wall: Long): Float = ((wall - viewStart).toFloat() / span) * size.width

        fun segment(startWall: Long, endWall: Long): Pair<Float, Float>? {
            val from = maxOf(startWall, viewStart)
            val to = minOf(endWall, viewEnd)
            if (to <= from) return null
            return xOf(from) to xOf(to)
        }

        fun markX(wall: Long): Float? = if (wall < viewStart || wall >= viewEnd) null else xOf(wall)

        val track = size.height / 4f
        val lane = track / 5f
        trace.practice.forEach { sit ->
            val (left, right) = segment(sit.startWall, sit.endWall) ?: return@forEach
            drawRoundRect(
                color = practiceColor,
                topLeft = Offset(left, track * 0.25f),
                size = Size((right - left).coerceAtLeast(2f), track * 0.5f),
                cornerRadius = CornerRadius(4f, 4f),
            )
        }
        trace.quietInterval?.let { interval ->
            segment(interval.first, interval.last)?.let { (left, right) ->
                val y = track * 0.82f
                drawLine(practiceColor, Offset(left, y), Offset(right, y), strokeWidth = 2.dp.toPx())
                listOf(left, right).forEach { x ->
                    drawLine(practiceColor, Offset(x, y - 5.dp.toPx()), Offset(x, y + 5.dp.toPx()), strokeWidth = 1.dp.toPx())
                }
            }
        }
        trace.sleepBands.forEach { band ->
            val (left, right) = segment(band.startWall, band.endWall) ?: return@forEach
            val top = track + lane * band.kind.lane() + lane * 0.15f
            val width = (right - left).coerceAtLeast(2f)
            val bandHeight = lane * 0.7f
            if (band.kind == SleepBandKind.UNKNOWN) {
                drawHatched(unknownColor, left, top, width, bandHeight)
            } else {
                val color =
                    when (band.kind) {
                        SleepBandKind.AWAKE -> awake
                        SleepBandKind.REM -> rem
                        SleepBandKind.LIGHT -> light
                        SleepBandKind.DEEP -> deep
                        SleepBandKind.UNKNOWN -> unknownColor
                    }
                drawRect(color = color, topLeft = Offset(left, top), size = Size(width, bandHeight))
            }
        }
        trace.outputs.forEach { mark ->
            val x = markX(mark.atWall) ?: return@forEach
            val y = track * 2.5f
            when (mark.kind) {
                OutputKind.EMITTED -> drawCircle(cueColor, 4f, Offset(x, y))
                OutputKind.UNCERTAIN -> drawCircle(cueColor, 4f, Offset(x, y), style = Stroke(1.5f))
                OutputKind.DEFERRED, OutputKind.SKIPPED -> drawCircle(cueColor, 4f, Offset(x, y), style = Stroke(1.5f))
            }
        }
        trace.recalls.forEach { mark ->
            val x = markX(mark.atWall) ?: return@forEach
            drawCircle(color = recallColor, radius = 5f, center = Offset(x, track * 3.5f))
        }
        selectedIndex?.let { trace.facts.getOrNull(it)?.atWall }?.let { markX(it) }?.let { x ->
            drawLine(cueColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
        }
    }
}

private fun SleepBandKind.lane(): Int = when (this) {
    SleepBandKind.AWAKE -> 0
    SleepBandKind.REM -> 1
    SleepBandKind.LIGHT -> 2
    SleepBandKind.DEEP -> 3
    SleepBandKind.UNKNOWN -> 4
}

private fun DrawScope.drawHatched(color: Color, left: Float, top: Float, width: Float, height: Float) {
    drawRect(color = color, topLeft = Offset(left, top), size = Size(width, height), style = Stroke(width = 2f))
    clipRect(left, top, left + width, top + height) {
        var x = left - height
        val end = left + width
        while (x < end) {
            drawLine(color, Offset(x, top + height), Offset(x + height, top), strokeWidth = 2f)
            x += 8f
        }
    }
}

@Composable
private fun timedFact(fact: TraceFact, clock: (Long) -> String, unknown: String, gap: String): String {
    val label = factLabel(fact, unknown, gap)
    val time = clock(fact.atWall)
    return if (time.isEmpty()) label else "$time · $label"
}

@Composable
private fun factLabel(fact: TraceFact, unknown: String, gap: String): String = when (fact) {
    is TraceFact.Practice -> stringResource(R.string.trace_practice, fact.minutes)

    is TraceFact.Sleep ->
        stringResource(
            R.string.trace_sleep,
            when (fact.kind) {
                SleepBandKind.AWAKE -> stringResource(R.string.stage_awake)
                SleepBandKind.REM -> stringResource(R.string.stage_rem)
                SleepBandKind.LIGHT -> stringResource(R.string.stage_light)
                SleepBandKind.DEEP -> stringResource(R.string.stage_deep)
                SleepBandKind.UNKNOWN -> unknown
            },
        )

    is TraceFact.Gap -> gap

    is TraceFact.Output ->
        stringResource(
            when (fact.kind) {
                OutputKind.EMITTED -> R.string.trace_output_emitted
                OutputKind.DEFERRED -> R.string.trace_output_deferred
                OutputKind.SKIPPED -> R.string.trace_output_skipped
                OutputKind.UNCERTAIN -> R.string.trace_output_uncertain
            },
        )

    is TraceFact.Recall ->
        stringResource(if (fact.hasMemo) R.string.trace_recall_memo else R.string.trace_recall)
}
