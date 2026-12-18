package dev.zen.core.designsystem.component

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.theme.ZenTheme

/**
 * Truthful stage geometry for [SequenceScore] (plan 0004 §3.3, §6.1, §6.3, U2.2).
 *
 * Timed, Count, OpenHorizon, and Repeat never share a false-equivalence duration bar:
 * - [Timed] shows a ruled segment annotated with exact duration.
 * - [Count] shows bead marks and explicit breath/count target (never fabricated minutes).
 * - [OpenHorizon] shows a minimum-time notch opening into an unclosed line.
 * - [Repeat] shows a left bracket enclosing its steps plus `× rounds`, never unrolling 108 rounds.
 */
@Immutable
sealed interface ScoreItem {
    val id: String
    val name: String

    @Immutable
    data class Timed(
        override val id: String,
        override val name: String,
        val durationLabel: String,
        val durationSeconds: Long,
        val previousDurationLabel: String? = null,
        val hasWave: Boolean = false,
    ) : ScoreItem

    @Immutable
    data class Count(
        override val id: String,
        override val name: String,
        val targetCount: Int,
        val countLabel: String,
        val previousCountLabel: String? = null,
        val hasWave: Boolean = false,
        val autoCountFromWave: Boolean = false,
    ) : ScoreItem

    @Immutable
    data class OpenHorizon(
        override val id: String,
        override val name: String,
        val minimumLabel: String,
        val previousMinimumLabel: String? = null,
    ) : ScoreItem

    @Immutable
    data class Repeat(
        override val id: String,
        override val name: String,
        val rounds: Int,
        val stepLines: List<String>,
        val breakLabel: String? = null,
        val totalLabel: String,
        val unchangedNote: String? = null,
    ) : ScoreItem
}

/**
 * Vertical, left-aligned practice score (plan 0004 §3.3, U2.2).
 *
 * Uses a single `1 px` axis and distinct stage glyphs without card-in-card borders.
 * At `200%` font scale, rows stack label above value so essential information never clips or scrolls
 * horizontally.
 */
@Composable
fun SequenceScore(
    items: List<ScoreItem>,
    modifier: Modifier = Modifier,
    onItemClick: ((String) -> Unit)? = null,
    expandedRepeatIds: Set<String> = emptySet(),
    onToggleRepeat: ((String) -> Unit)? = null,
    bookend: Boolean = false,
    canOpen: (ScoreItem) -> Boolean = { true },
) {
    var unfolded by rememberSaveable(items.size) { mutableStateOf(false) }
    val order = staveOrder(items.size, expanded = !bookend || unfolded)
    val maxTimedSeconds =
        items.filterIsInstance<ScoreItem.Timed>().maxOfOrNull { it.durationSeconds }?.coerceAtLeast(1L) ?: 1L
    val largeFont = isLargeFontScale()
    val axisColor = ZenTheme.colors.hairline
    val accentColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    val reduced = dev.zen.core.designsystem.theme.isReducedMotionEnabled()
    Box(modifier.fillMaxWidth().testTag("sequence_score")) {
        Canvas(Modifier.matchParentSize()) {
            val x = 24.dp.toPx()
            drawLine(
                color = axisColor,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.dp.toPx(),
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 12.dp).then(
                if (reduced) {
                    Modifier
                } else {
                    Modifier.animateContentSize(androidx.compose.animation.core.tween(140))
                },
            ),
        ) {
            order.forEach { index ->
                if (index < 0) {
                    val hidden = items.size - 3
                    Text(
                        "⋮  +$hidden inner stages",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { unfolded = true }
                            .padding(start = 32.dp, top = 8.dp, bottom = 8.dp)
                            .semantics { contentDescription = "$hidden inner stages folded. Show them." }
                            .testTag("stave_bookend"),
                    )
                    return@forEach
                }
                val item = items[index]
                val clickHandler: (() -> Unit)? =
                    when {
                        item is ScoreItem.Repeat && onToggleRepeat != null -> ({ onToggleRepeat(item.id) })
                        onItemClick != null && canOpen(item) -> ({ onItemClick(item.id) })
                        else -> null
                    }
                val isRepeatExpanded = item is ScoreItem.Repeat && item.id in expandedRepeatIds
                ScoreRow(
                    item = item,
                    index = index,
                    maxTimedSeconds = maxTimedSeconds,
                    largeFont = largeFont,
                    axisColor = axisColor,
                    accentColor = accentColor,
                    secondaryColor = secondaryColor,
                    isRepeatExpanded = isRepeatExpanded,
                    onClick = clickHandler,
                )
            }
        }
    }
}

@Composable
private fun ScoreRow(
    item: ScoreItem,
    index: Int,
    maxTimedSeconds: Long,
    largeFont: Boolean,
    axisColor: Color,
    accentColor: Color,
    secondaryColor: Color,
    isRepeatExpanded: Boolean,
    onClick: (() -> Unit)?,
) {
    val minRowHeight =
        when (item) {
            is ScoreItem.Timed -> {
                val ratio = (item.durationSeconds.toFloat() / maxTimedSeconds.toFloat()).coerceIn(0f, 1f)
                (28f + ratio * 20f).dp
            }

            is ScoreItem.Count -> 32.dp

            is ScoreItem.OpenHorizon -> 32.dp

            is ScoreItem.Repeat -> 40.dp
        }

    val accessibilityText =
        when (item) {
            is ScoreItem.Timed -> {
                val value =
                    if (item.previousDurationLabel != null) {
                        "${item.previousDurationLabel} to ${item.durationLabel}"
                    } else {
                        item.durationLabel
                    }
                val wave = if (item.hasWave) ", Pranic Wave" else ""
                "${item.name}, timed, $value$wave"
            }

            is ScoreItem.Count -> {
                val value =
                    if (item.previousCountLabel != null) {
                        "${item.previousCountLabel} to ${item.countLabel}"
                    } else {
                        item.countLabel
                    }
                val mode = if (item.autoCountFromWave) ", counted from wave" else ""
                "${item.name}, counted, $value$mode"
            }

            is ScoreItem.OpenHorizon -> {
                val value =
                    if (item.previousMinimumLabel != null) {
                        "${item.previousMinimumLabel} to ${item.minimumLabel}"
                    } else {
                        item.minimumLabel
                    }
                "${item.name}, open-ended, $value"
            }

            is ScoreItem.Repeat -> {
                val note = item.unchangedNote?.let { ", $it" }.orEmpty()
                "${item.name}, repeat ${item.rounds} rounds, ${item.totalLabel}$note"
            }
        }

    val rowModifier =
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = if (onClick != null) ZenTheme.spacing.minControlHeight else minRowHeight)
            .height(IntrinsicSize.Min)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .semantics(mergeDescendants = true) { contentDescription = accessibilityText }
            .testTag("score_item_$index")

    Row(
        modifier = rowModifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScoreGlyph(
            item = item,
            axisColor = axisColor,
            accentColor = accentColor,
            modifier =
            Modifier
                .width(24.dp)
                .fillMaxHeight()
                .defaultMinSize(minHeight = 24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            when (item) {
                is ScoreItem.Timed -> {
                    ScoreLabelValueLayout(
                        largeFont = largeFont,
                        label = item.name,
                        value = item.durationLabel,
                        previousValue = item.previousDurationLabel,
                        supporting = if (item.hasWave) "Pranic Wave" else null,
                        secondaryColor = secondaryColor,
                    )
                }

                is ScoreItem.Count -> {
                    val supporting =
                        when {
                            item.autoCountFromWave -> "Wave counted"
                            item.hasWave -> "Pranic Wave"
                            else -> null
                        }
                    ScoreLabelValueLayout(
                        largeFont = largeFont,
                        label = item.name,
                        value = item.countLabel,
                        previousValue = item.previousCountLabel,
                        supporting = supporting,
                        secondaryColor = secondaryColor,
                    )
                }

                is ScoreItem.OpenHorizon -> {
                    ScoreLabelValueLayout(
                        largeFont = largeFont,
                        label = item.name,
                        value = item.minimumLabel,
                        previousValue = item.previousMinimumLabel,
                        supporting = null,
                        secondaryColor = secondaryColor,
                    )
                }

                is ScoreItem.Repeat -> {
                    ScoreLabelValueLayout(
                        largeFont = largeFont,
                        label = item.name,
                        value = "×${item.rounds}",
                        previousValue = null,
                        supporting = item.unchangedNote ?: item.totalLabel,
                        secondaryColor = secondaryColor,
                    )
                    if (isRepeatExpanded || item.stepLines.size <= 3) {
                        item.stepLines.forEach { stepLine ->
                            Text(
                                text = stepLine,
                                style = ZenTheme.typographyTokens.instrumentLabel,
                                color = secondaryColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        item.breakLabel?.let { brk ->
                            Text(
                                text = brk,
                                style = ZenTheme.typographyTokens.instrumentLabel,
                                color = secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Text(
                            text = "${item.stepLines.size} steps · ${item.totalLabel}",
                            style = ZenTheme.typographyTokens.instrumentLabel,
                            color = secondaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreLabelValueLayout(
    largeFont: Boolean,
    label: String,
    value: String,
    previousValue: String?,
    supporting: String?,
    secondaryColor: Color,
) {
    if (largeFont) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        ValueWithOptionalDelta(
            value = value,
            previousValue = previousValue,
            secondaryColor = secondaryColor,
        )
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            ValueWithOptionalDelta(
                value = value,
                previousValue = previousValue,
                secondaryColor = secondaryColor,
            )
        }
    }
    if (!supporting.isNullOrBlank()) {
        Text(
            text = supporting,
            style = ZenTheme.typographyTokens.instrumentLabel,
            color = secondaryColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ValueWithOptionalDelta(
    value: String,
    previousValue: String?,
    secondaryColor: Color,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!previousValue.isNullOrBlank() && previousValue != value) {
            Text(
                text = previousValue,
                style = ZenTheme.typographyTokens.labelMono.copy(textDecoration = TextDecoration.LineThrough),
                color = secondaryColor,
                maxLines = 1,
            )
            Text(
                text = "→",
                style = ZenTheme.typographyTokens.labelMono,
                color = secondaryColor,
                maxLines = 1,
            )
        }
        Text(
            text = value,
            style = ZenTheme.typographyTokens.labelMono,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}

@Composable
private fun ScoreGlyph(
    item: ScoreItem,
    axisColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val cx = size.width / 2f
        val strokePx = 2.dp.toPx()
        val hairlinePx = 1f
        when (item) {
            is ScoreItem.Timed -> {
                // Ruled vertical segment with subtle end caps
                drawLine(
                    color = accentColor,
                    start = Offset(cx, 2.dp.toPx()),
                    end = Offset(cx, (size.height - 2.dp.toPx()).coerceAtLeast(4.dp.toPx())),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = axisColor,
                    start = Offset(cx - 3.dp.toPx(), 2.dp.toPx()),
                    end = Offset(cx + 3.dp.toPx(), 2.dp.toPx()),
                    strokeWidth = hairlinePx,
                )
                drawLine(
                    color = axisColor,
                    start = Offset(cx - 3.dp.toPx(), (size.height - 2.dp.toPx()).coerceAtLeast(4.dp.toPx())),
                    end = Offset(cx + 3.dp.toPx(), (size.height - 2.dp.toPx()).coerceAtLeast(4.dp.toPx())),
                    strokeWidth = hairlinePx,
                )
            }

            is ScoreItem.Count -> {
                // Three discrete bead marks (never 108 dots, never a duration bar)
                val radius = 2.2.dp.toPx()
                val cy = size.height / 2f
                val step = 6.dp.toPx()
                listOf(cy - step, cy, cy + step).forEach { y ->
                    drawCircle(
                        color = accentColor,
                        radius = radius,
                        center = Offset(cx, y.coerceIn(radius, (size.height - radius).coerceAtLeast(radius))),
                    )
                }
            }

            is ScoreItem.OpenHorizon -> {
                // Minimum-time notch opening into a dashed open-ended line
                val top = 3.dp.toPx()
                val notchY = size.height * 0.45f
                drawLine(
                    color = accentColor,
                    start = Offset(cx, top),
                    end = Offset(cx, notchY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = accentColor,
                    start = Offset(cx - 4.dp.toPx(), notchY),
                    end = Offset(cx + 4.dp.toPx(), notchY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = axisColor,
                    start = Offset(cx, notchY + 3.dp.toPx()),
                    end = Offset(cx, (size.height - 1.dp.toPx()).coerceAtLeast(notchY + 4.dp.toPx())),
                    strokeWidth = hairlinePx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                )
            }

            is ScoreItem.Repeat -> {
                // Left-aligned bracket enclosing the repeat block
                val top = 2.dp.toPx()
                val bottom = (size.height - 2.dp.toPx()).coerceAtLeast(top + 4.dp.toPx())
                val tickRight = (cx + 6.dp.toPx()).coerceAtMost(size.width)
                drawLine(
                    color = accentColor,
                    start = Offset(cx, top),
                    end = Offset(cx, bottom),
                    strokeWidth = strokePx,
                )
                drawLine(
                    color = accentColor,
                    start = Offset(cx, top),
                    end = Offset(tickRight, top),
                    strokeWidth = strokePx,
                )
                drawLine(
                    color = accentColor,
                    start = Offset(cx, bottom),
                    end = Offset(tickRight, bottom),
                    strokeWidth = strokePx,
                )
            }
        }
    }
}
