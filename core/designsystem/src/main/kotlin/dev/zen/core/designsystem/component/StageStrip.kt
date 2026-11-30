package dev.zen.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.theme.ZenTheme

enum class StageVisualKind {
    TIMED,
    COUNT,
    OPEN_HORIZON,
}

@Immutable
data class StageStripSegment(
    val id: String,
    val weight: Float,
    val kind: StageVisualKind,
    val label: String = "",
)

@Composable
fun StageStrip(
    segments: List<StageStripSegment>,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    segmentGap: Dp = 2.dp,
) {
    val colors = ZenTheme.colors
    val timedColor = colors.stageTimed
    val countColor = colors.stageCount
    val openHorizonColor = colors.stageOpenHorizon
    val validSegments = segments.filter { it.weight > 0f }
    val summaryDescription =
        if (validSegments.isEmpty()) {
            "No stages"
        } else {
            val labels =
                validSegments.joinToString(", ") { seg ->
                    seg.label.ifBlank { seg.kind.name.lowercase().replace('_', ' ') }
                }
            "${validSegments.size} stages: $labels"
        }

    Canvas(
        modifier =
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = summaryDescription },
    ) {
        if (validSegments.isEmpty()) return@Canvas

        val gapPx = segmentGap.toPx()
        val totalGapPx = gapPx * (validSegments.size - 1).coerceAtLeast(0)
        val availableWidth = (size.width - totalGapPx).coerceAtLeast(0f)
        val totalWeight = validSegments.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1e-6f)
        val radius = CornerRadius(size.height / 2f, size.height / 2f)

        var currentX = 0f
        validSegments.forEachIndexed { index, segment ->
            val segmentWidth =
                if (index == validSegments.lastIndex) {
                    (size.width - currentX).coerceAtLeast(0f)
                } else {
                    (availableWidth * (segment.weight / totalWeight)).coerceAtLeast(0f)
                }
            val color =
                when (segment.kind) {
                    StageVisualKind.TIMED -> timedColor
                    StageVisualKind.COUNT -> countColor
                    StageVisualKind.OPEN_HORIZON -> openHorizonColor
                }
            if (segmentWidth > 0f) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x = currentX, y = 0f),
                    size = Size(width = segmentWidth, height = size.height),
                    cornerRadius = radius,
                )
            }
            currentX += segmentWidth + gapPx
        }
    }
}
