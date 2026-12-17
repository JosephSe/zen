package dev.zen.feature.liminal.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.SleepStage
import dev.zen.feature.liminal.domain.SleepStageInterval
import dev.zen.feature.liminal.domain.SweetSpot
import java.util.Date

/**
 * Stepped Hypnogram Architecture chart overlaying wearable sleep stages (Awake / REM / Light / Deep)
 * with Ghost Chime dashed markers, bookmark pins, and glowing Sweet Spot nodes.
 * Uses only active theme tokens so it collapses cleanly to 590 nm amber in Night Amber mode.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HypnogramChart(
    record: NightRecord,
    spots: List<SweetSpot>,
    stages: List<SleepStageInterval>,
    modifier: Modifier = Modifier,
    canvasTestTag: String = "summary_timeline",
) {
    val context = LocalContext.current
    val clockFormat = remember(context) { DateFormat.getTimeFormat(context) }
    val clock: (Long) -> String = { clockFormat.format(Date(it)) }

    val awakeColor = ZenTheme.colors.hypnoAwake
    val remColor = ZenTheme.colors.hypnoRem
    val lightColor = ZenTheme.colors.hypnoLight
    val deepColor = ZenTheme.colors.hypnoDeep
    val gridColor = ZenTheme.colors.cardBorder.copy(alpha = 0.7f)
    val cueColor = MaterialTheme.colorScheme.onSurfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val bookmarkColor = MaterialTheme.colorScheme.secondary
    val unknownColor = MaterialTheme.colorScheme.outline

    val start = record.startedWall
    val span = (record.endedWall - start).coerceAtLeast(1L)
    val description =
        stringResource(
            R.string.summary_timeline_cd,
            record.cuesFired,
            record.bookmarksCount,
            spots.size,
        )

    val largeFont = isLargeFontScale()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Legend row only when wearable sleep stages are actually present.
        if (stages.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LegendItem(stringResource(R.string.stage_awake), awakeColor)
                LegendItem(stringResource(R.string.stage_rem), remColor)
                LegendItem(stringResource(R.string.stage_light), lightColor)
                LegendItem(stringResource(R.string.stage_deep), deepColor)
                if (stages.any { it.stage == SleepStage.SLEEPING || it.stage == SleepStage.UNKNOWN }) {
                    LegendItem(stringResource(R.string.stage_unknown), MaterialTheme.colorScheme.outline)
                }
            }
        }

        // Recessed chart canvas + clock ticks
        RecessedWell(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val ticks = if (largeFont) listOf(0, 2, 4) else (0..4).toList()
                for (i in ticks) {
                    val t = start + (span * i) / 4L
                    Text(
                        text = clock(t),
                        style = ZenTheme.typographyTokens.labelMono,
                        color = if (i == 3) primaryColor else MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Canvas(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .testTag(canvasTestTag)
                    .semantics { contentDescription = description },
            ) {
                fun xOf(wall: Long): Float = ((wall - start).toFloat() / span).coerceIn(0f, 1f) * size.width

                val yAwake = size.height * 0.12f
                val yRem = size.height * 0.34f
                val yUnknown = size.height * 0.48f
                val yLight = size.height * 0.62f
                val yDeep = size.height * 0.88f

                fun yFor(stage: SleepStage): Float = when (stage) {
                    SleepStage.AWAKE -> yAwake
                    SleepStage.REM -> yRem
                    SleepStage.LIGHT -> yLight
                    SleepStage.DEEP -> yDeep
                    SleepStage.SLEEPING, SleepStage.UNKNOWN -> yUnknown
                }

                fun colorFor(stage: SleepStage): Color = when (stage) {
                    SleepStage.AWAKE -> awakeColor
                    SleepStage.REM -> remColor
                    SleepStage.LIGHT -> lightColor
                    SleepStage.DEEP -> deepColor
                    SleepStage.SLEEPING, SleepStage.UNKNOWN -> unknownColor
                }

                // Subtle horizontal guide lines
                listOf(yAwake, yRem, yLight, yDeep).forEach { y ->
                    drawLine(
                        color = gridColor.copy(alpha = 0.45f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                // Draw stepped hypnogram waveform if stages exist
                val sortedStages = stages.sortedBy { it.startWall }
                if (sortedStages.isNotEmpty()) {
                    var prevEndX: Float? = null
                    var prevY: Float? = null
                    val strokePx = 2.4.dp.toPx()

                    sortedStages.forEach { interval ->
                        val left = xOf(interval.startWall)
                        val right = xOf(interval.endWall)
                        val y = yFor(interval.stage)
                        val stageColor = colorFor(interval.stage)

                        // Vertical transition connector
                        val previousEndX = prevEndX
                        val previousY = prevY
                        if (previousEndX != null && previousY != null && left - previousEndX < size.width * 0.08f) {
                            drawLine(
                                color = stageColor.copy(alpha = 0.7f),
                                start = Offset(previousEndX, previousY),
                                end = Offset(left, y),
                                strokeWidth = 1.5.dp.toPx(),
                            )
                        }

                        if (right > left) {
                            // Subtle vertical wash under REM and Deep tiers
                            if (interval.stage == SleepStage.REM || interval.stage == SleepStage.DEEP) {
                                val fillPath =
                                    Path().apply {
                                        moveTo(left, y)
                                        lineTo(right, y)
                                        lineTo(right, size.height)
                                        lineTo(left, size.height)
                                        close()
                                    }
                                drawPath(
                                    path = fillPath,
                                    brush =
                                    Brush.verticalGradient(
                                        colors = listOf(stageColor.copy(alpha = 0.22f), Color.Transparent),
                                        startY = y,
                                        endY = size.height,
                                    ),
                                )
                            }
                            drawLine(
                                color = stageColor,
                                start = Offset(left, y),
                                end = Offset(right, y),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round,
                            )
                        }
                        prevEndX = right
                        prevY = y
                    }
                }

                // Overlay Ghost Chime dashed rails, bookmarks, and Sweet Spot glow nodes
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                val sweetCues = spots.map { it.cue }.toSet()
                val baseY = size.height * 0.94f

                record.events.forEach { event ->
                    val px = xOf(event.atWall)
                    when (event.kind) {
                        NightEventKind.CONDITIONING_PULSE ->
                            drawCircle(gridColor, 2.dp.toPx(), Offset(px, baseY))

                        NightEventKind.GHOST_CUE_FIRED, NightEventKind.WBTB_WAKE -> {
                            val isSweet = event in sweetCues
                            val lineColor = if (isSweet) primaryColor else cueColor.copy(alpha = 0.6f)
                            drawLine(
                                color = lineColor,
                                start = Offset(px, 4.dp.toPx()),
                                end = Offset(px, size.height),
                                strokeWidth = if (isSweet) 1.8.dp.toPx() else 1.2.dp.toPx(),
                                pathEffect = dashEffect,
                            )
                            if (isSweet) {
                                drawCircle(
                                    color = primaryColor.copy(alpha = 0.25f),
                                    radius = 9.dp.toPx(),
                                    center = Offset(px, yRem),
                                )
                                drawCircle(
                                    color = primaryColor,
                                    radius = 4.5.dp.toPx(),
                                    center = Offset(px, yRem),
                                    style = Stroke(width = 2.dp.toPx()),
                                )
                            }
                        }

                        NightEventKind.OUTPUT_REPORT, NightEventKind.CALIBRATION_SKIPPED, NightEventKind.GHOST_CUE_DEFERRED ->
                            drawCircle(cueColor.copy(alpha = 0.65f), 2.5.dp.toPx(), Offset(px, baseY - 6.dp.toPx()))

                        NightEventKind.USER_BOOKMARK -> {
                            drawLine(
                                color = bookmarkColor,
                                start = Offset(px, 0f),
                                end = Offset(px, size.height),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            if (event.audioMemo != null) {
                                drawCircle(bookmarkColor, 4.dp.toPx(), Offset(px, 5.dp.toPx()))
                            }
                        }
                    }
                }
            }

            // Bottom callout strip for chimes & sweet spot
            val chimeEvents = record.events.filter { it.kind == NightEventKind.GHOST_CUE_FIRED }.take(3)
            val topSpot = spots.firstOrNull()
            if (chimeEvents.isNotEmpty() || topSpot != null) {
                Spacer(Modifier.height(6.dp))
                val callouts =
                    buildList {
                        if (topSpot != null) {
                            val before = chimeEvents.firstOrNull { it.atWall < topSpot.cue.atWall }
                            val after = chimeEvents.lastOrNull { it.atWall > topSpot.cue.atWall }
                            if (before != null) {
                                add(Triple("${clock(before.atWall)} ${stageSuffixFor(before.atWall, stages)}", false, 1f))
                            }
                            add(Triple("${clock(topSpot.cue.atWall)} SWEET SPOT", true, 1.4f))
                            if (after != null) {
                                add(Triple("${clock(after.atWall)} ${stageSuffixFor(after.atWall, stages)}", false, 1f))
                            }
                        } else {
                            chimeEvents.forEachIndexed { idx, ev ->
                                add(Triple("${clock(ev.atWall)} G${idx + 1}", false, 1f))
                            }
                        }
                    }
                if (largeFont) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        callouts.forEach { (label, highlighted, _) ->
                            CalloutChip(
                                label = label,
                                highlighted = highlighted,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        callouts.forEach { (label, highlighted, weight) ->
                            CalloutChip(
                                label = label,
                                highlighted = highlighted,
                                modifier = Modifier.weight(weight),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun stageSuffixFor(wall: Long, stages: List<SleepStageInterval>): String = when (stages.firstOrNull { wall in it.startWall..it.endWall }?.stage) {
    SleepStage.REM -> "REM"
    SleepStage.LIGHT -> "LIGHT"
    SleepStage.DEEP -> "DEEP"
    SleepStage.AWAKE -> "AWAKE"
    SleepStage.SLEEPING, SleepStage.UNKNOWN -> "UNKNOWN"
    null -> "CHIME"
}

@Composable
private fun LegendItem(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier =
            Modifier
                .size(width = 10.dp, height = 6.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
        Text(
            text = label,
            style = ZenTheme.typographyTokens.labelMono,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CalloutChip(
    label: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, if (highlighted) MaterialTheme.colorScheme.primary else ZenTheme.colors.cardBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = if (highlighted) Icons.Rounded.Star else Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                style = ZenTheme.typographyTokens.labelMono,
                color = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
