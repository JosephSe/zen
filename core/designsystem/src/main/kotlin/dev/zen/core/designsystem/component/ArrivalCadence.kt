package dev.zen.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos

@Composable
fun MarkInhale(count: Int, mark: () -> Unit) {
    Text("Tap at the start of five natural inhales. Keep breathing as usual.")
    Text("$count of 5 marked", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Button(onClick = mark, modifier = Modifier.fillMaxWidth().height(80.dp)) { Text("Mark inhale") }
}

@Composable
fun ArrivalCadence(inhale: Long, exhale: Long) {
    val accent = MaterialTheme.colorScheme.primary
    val split = inhale.toFloat() / (inhale + exhale)
    Canvas(Modifier.fillMaxWidth().height(64.dp)) {
        val curve = Path()
        for (i in 0..120) {
            val x = i / 120f
            val phase = if (x < split) x / split else (1 - x) / (1 - split)
            val y = size.height * (0.5f + 0.4f * cos(PI * phase).toFloat())
            if (i == 0) curve.moveTo(0f, y) else curve.lineTo(size.width * x, y)
        }
        drawPath(curve, accent, style = Stroke(2.dp.toPx()))
        drawCircle(accent, 4.dp.toPx(), Offset(split * size.width, size.height * 0.1f))
    }
    Text("Inhale ${inhale / 1000.0} s · Exhale ${exhale / 1000.0} s · No holds")
}
