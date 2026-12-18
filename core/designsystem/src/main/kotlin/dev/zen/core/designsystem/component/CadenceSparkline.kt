package dev.zen.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun CadenceSparkline(gapsDs: List<Int>, summary: String, modifier: Modifier = Modifier, color: Color = Color(0xFF63645A)) {
    Canvas(
        modifier
            .fillMaxWidth()
            .height(24.dp)
            .semantics { contentDescription = summary }
            .testTag("cadence_sparkline"),
    ) {
        if (gapsDs.size < 2) return@Canvas
        val max = gapsDs.max().coerceAtLeast(1)
        val step = size.width / (gapsDs.size - 1)
        gapsDs.zipWithNext().forEachIndexed { index, (a, b) ->
            val x0 = index * step
            val x1 = (index + 1) * step
            val y0 = size.height - (a.toFloat() / max) * size.height
            val y1 = size.height - (b.toFloat() / max) * size.height
            drawLine(color, Offset(x0, y0), Offset(x1, y1), strokeWidth = 1.5f, cap = StrokeCap.Round)
        }
    }
}
