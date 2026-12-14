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
import androidx.compose.ui.graphics.drawscope.Stroke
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

/** Previous, whole-night, and next windows. A full window steps into a half; a zoomed window pans by half its span. */
internal fun traceWindow(
    fullStart: Long,
    fullEnd: Long,
    viewStart: Long,
    viewEnd: Long,
    step: Int,
): Pair<Long, Long> {
    if (step == 0 || fullEnd <= fullStart) return fullStart to fullEnd
    val span = (viewEnd - viewStart).coerceAtLeast(1L)
    val atFull = viewStart <= fullStart && viewEnd >= fullEnd
    val width = if (atFull) (span / 2L).coerceAtLeast(1L) else span
    val shift = if (atFull) 0L else width / 2L
    val rawStart =
        when {
            step < 0 && atFull -> fullStart
            step < 0 -> viewStart - shift
            atFull -> fullStart + span / 2L
            else -> viewStart + shift
        }
    val start = rawStart.coerceIn(fullStart, (fullEnd - 1L).coerceAtLeast(fullStart))
    val end = (start + width).coerceIn(start + 1L, fullEnd)
    return start to end
}

/**
 * Four-track night trace (plan 0004 §3.7, U4.2).
 * Unknown sleep is outlined, not filled as Light. Gaps are empty. At large type the list is primary.
 */
@Composable
internal fun NightTracePanel(
    trace: NightTrace,
    onChooseOrigin: (String) -> Unit,
    onCompare: () -> Unit,
    modifier: Modifier = Modifier,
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
        if (trace.uncertainOutputs > 0) {
            Text(
                text = stringResource(R.string.trace_uncertain, trace.uncertainOutputs),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("trace_uncertain"),
            )
        }
        TraceCanvas(
            trace = trace,
            viewStart = viewStart,
            viewEnd = viewEnd,
            largeFont = largeFont,
            onSelect = { selected = it },
            onPan = { dxFraction ->
                val span = (viewEnd - viewStart).coerceAtLeast(1L)
                val shift = (dxFraction * span).toLong()
                val movedStart = (viewStart - shift).coerceIn(fullStart, (fullEnd - 1L).coerceAtLeast(fullStart))
                val movedEnd = (movedStart + span).coerceIn(movedStart + 1L, fullEnd)
                viewStart = movedStart
                viewEnd = movedEnd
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
                text = factLabel(fact, unknownLabel, gapLabel),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("trace_selected"),
            )
        }
        trace.facts.forEachIndexed { index, fact ->
            TextButton(
                onClick = { selected = index },
                modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("trace_fact_$index"),
            ) {
                Text(factLabel(fact, unknownLabel, gapLabel))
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
private fun TraceCanvas(
    trace: NightTrace,
    viewStart: Long,
    viewEnd: Long,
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
                            onPan(-delta / size.width)
                        }
                    }
                }
            }
        }
    Canvas(
        modifier =
        Modifier
            .fillMaxWidth()
            .height(112.dp)
            .then(input)
            .testTag("trace_canvas"),
    ) {
        val span = (viewEnd - viewStart).coerceAtLeast(1L).toFloat()
        fun xOf(wall: Long): Float = ((wall - viewStart).toFloat() / span).coerceIn(0f, 1f) * size.width
        val row = size.height / 4f
        trace.practice.forEach { sit ->
            val left = xOf(sit.startWall)
            val right = xOf(sit.endWall)
            drawRoundRect(
                color = practiceColor,
                topLeft = Offset(left, row * 0.25f),
                size = Size((right - left).coerceAtLeast(2f), row * 0.5f),
                cornerRadius = CornerRadius(4f, 4f),
            )
        }
        trace.sleepBands.forEach { band ->
            val left = xOf(band.startWall)
            val right = xOf(band.endWall)
            val top = row + row * 0.2f
            val bandSize = Size((right - left).coerceAtLeast(2f), row * 0.6f)
            if (band.kind == SleepBandKind.UNKNOWN) {
                drawRect(color = unknownColor, topLeft = Offset(left, top), size = bandSize, style = Stroke(width = 2f))
            } else {
                val color =
                    when (band.kind) {
                        SleepBandKind.AWAKE -> awake
                        SleepBandKind.REM -> rem
                        SleepBandKind.LIGHT -> light
                        SleepBandKind.DEEP -> deep
                        SleepBandKind.UNKNOWN -> unknownColor
                    }
                drawRect(color = color, topLeft = Offset(left, top), size = bandSize)
            }
        }
        trace.outputs.forEach { mark ->
            val x = xOf(mark.atWall)
            val y = row * 2.5f
            if (mark.kind == OutputKind.SKIPPED) {
                drawLine(cueColor, Offset(x - 4f, y - 4f), Offset(x + 4f, y + 4f), strokeWidth = 2f)
                drawLine(cueColor, Offset(x - 4f, y + 4f), Offset(x + 4f, y - 4f), strokeWidth = 2f)
            } else {
                drawLine(cueColor, Offset(x, row * 2f), Offset(x, row * 3f), strokeWidth = 2f)
            }
        }
        trace.recalls.forEach { mark ->
            drawCircle(color = recallColor, radius = 5f, center = Offset(xOf(mark.atWall), row * 3.5f))
        }
    }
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
            if (fact.kind == OutputKind.EMITTED) R.string.trace_output_emitted else R.string.trace_output_skipped,
        )

    is TraceFact.Recall ->
        stringResource(if (fact.hasMemo) R.string.trace_recall_memo else R.string.trace_recall)
}
