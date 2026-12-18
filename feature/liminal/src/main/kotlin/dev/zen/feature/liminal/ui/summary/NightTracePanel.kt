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
        EvidenceStave(
            trace = trace,
            viewStart = viewStart,
            viewEnd = viewEnd,
            selected = selected,
            onSelect = { selected = it },
            clock = clock,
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
private fun EvidenceStave(
    trace: NightTrace,
    viewStart: Long,
    viewEnd: Long,
    selected: Int?,
    onSelect: (Int) -> Unit,
    clock: (Long) -> String,
) {
    val shown = trace.facts.filter { it.atWall in viewStart..viewEnd }
    Column(Modifier.fillMaxWidth().testTag("evidence_stave"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        shown.forEach { fact ->
            val index = trace.facts.indexOf(fact)
            val mark = when (fact) {
                is TraceFact.Output -> when (fact.kind) {
                    OutputKind.EMITTED -> "●"
                    OutputKind.DEFERRED -> "○"
                    OutputKind.SKIPPED -> "✕"
                    OutputKind.UNCERTAIN -> "◌"
                }

                is TraceFact.Recall -> if (fact.hasMemo) "◈" else "◆"

                is TraceFact.Sleep -> "∼"

                is TraceFact.Practice -> "│"

                is TraceFact.Gap -> "·"
            }
            TextButton(
                onClick = { onSelect(index) },
                modifier = Modifier.fillMaxWidth().testTag("evidence_row_$index"),
            ) {
                Text(
                    "$mark  ${clock(fact.atWall)}",
                    color = if (selected == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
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
