package dev.zen.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Calibrated geometric Bindu emblem: concentric hairline rings framing a central luminescent dot.
 * Uses only Compose Canvas and active theme tokens so it remains strictly 590 nm safe in Night Amber.
 */
@Composable
fun ZenBinduEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    ringColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
) {
    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val radius = this.size.minDimension / 2f
        val stroke = 1.25.dp.toPx()

        // Outer subtle halo
        drawCircle(
            brush =
            Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = 0.22f), Color.Transparent),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
        // Outer precision ring
        drawCircle(
            color = ringColor,
            radius = radius - stroke,
            center = center,
            style = Stroke(width = stroke),
        )
        // Inner orbital ring
        drawCircle(
            color = accentColor.copy(alpha = 0.45f),
            radius = radius * 0.56f,
            center = center,
            style = Stroke(width = stroke),
        )
        // Central Bindu point
        drawCircle(
            color = accentColor,
            radius = radius * 0.19f,
            center = center,
        )
    }
}
