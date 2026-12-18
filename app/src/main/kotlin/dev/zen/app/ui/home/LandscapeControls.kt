package dev.zen.app.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zen.app.R
import dev.zen.core.common.SanctumFace
import dev.zen.core.designsystem.component.isLargeFontScale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal val Paper = Color(0xFFF6F3EB)
internal val Ink = Color(0xFF252922)

// Static transparent foregrounds from 0005-zen.html. Only the disc changes with the stop.
@Composable
internal fun Landscape(index: Int, amber: Boolean) {
    val background = MaterialTheme.colorScheme.background
    val dark = !amber && background != Paper
    Box {
        Canvas(Modifier.fillMaxSize()) {
            val radius = minOf(size.height * .174f, size.width * .108f)
            val point = Offset(size.width * (.5f + (index - 1) * .145f), size.height * .335f)
            drawCircle(if (amber) Color(0xFFE05A00) else Color(0xFFDB5933), radius, point)
            if (amber) drawCircle(Color.Black, radius * .94f, point + Offset(radius * .45f, -radius * .3f))
        }
        val tint = if (dark) {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -.38f, 0f, 0f, 0f, background.red * 255 + 93.48f,
                        0f, -.38f, 0f, 0f, background.green * 255 + 92.34f,
                        0f, 0f, -.38f, 0f, background.blue * 255 + 89.3f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        } else {
            null
        }
        Image(
            painterResource(if (amber) R.drawable.ridges_night else R.drawable.ridges_day),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
            colorFilter = tint,
        )
    }
}

internal enum class Glyph { Book, Settings, Sun, Moon, Tune, Down, Arrow }

@Composable
private fun Mark(glyph: Glyph, color: Color = MaterialTheme.colorScheme.onBackground) {
    Canvas(Modifier.size(20.dp)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            fun line(x: Float, y: Float, u: Float, v: Float) = drawLine(color, Offset(x, y), Offset(u, v), 1.65f, StrokeCap.Round)
            val ring = Stroke(1.6f)
            when (glyph) {
                Glyph.Book -> {
                    drawRoundRect(color, Offset(4f, 3f), Size(16f, 18f), androidx.compose.ui.geometry.CornerRadius(2f), style = ring)
                    line(9f, 3f, 9f, 21f)
                    line(13f, 8f, 16f, 8f)
                }

                Glyph.Arrow -> {
                    line(3f, 12f, 20f, 12f)
                    line(13f, 5f, 20f, 12f)
                    line(13f, 19f, 20f, 12f)
                }

                Glyph.Down -> {
                    line(6f, 9f, 12f, 15f)
                    line(12f, 15f, 18f, 9f)
                }

                Glyph.Sun -> {
                    drawCircle(color, 4f, Offset(12f, 12f), style = ring)
                    repeat(8) {
                        val angle = it * .7853982f
                        val vector = Offset(cos(angle), sin(angle))
                        drawLine(color, Offset(12f, 12f) + vector * 7f, Offset(12f, 12f) + vector * 9f, 1.6f, StrokeCap.Round)
                    }
                }

                Glyph.Moon -> {
                    drawArc(color, 5f, 260f, false, Offset(4f, 4f), Size(16f, 16f), style = ring)
                    drawArc(color, 82f, 106f, false, Offset(11.2f, -3f), Size(16f, 16f), style = ring)
                }

                Glyph.Settings, Glyph.Tune -> {
                    val tune = glyph == Glyph.Tune
                    val points = if (tune) listOf(19f, 15f, 12f) else listOf(10f, 15f)
                    points.forEachIndexed { i, x ->
                        val y = if (tune) 6f + i * 6 else 7f + i * 10
                        line(3f, y, x - 3, y)
                        if (!tune) line(x + 3, y, 21f, y)
                        drawCircle(color, 2f, Offset(x, y), style = ring)
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeHeader(studio: () -> Unit, journal: () -> Unit, settings: () -> Unit) {
    val large = isLargeFontScale()
    val studioLabel = stringResource(R.string.door_studio)
    val journalLabel = stringResource(R.string.door_journal)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("sanctum_door_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("door_studio")
                .clickable(role = Role.Button, onClick = studio),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The launcher's transparent safe margins extend outside the header's 34 dp slot.
            Image(
                painter = painterResource(R.drawable.ic_launcher_monochrome),
                contentDescription = null,
                modifier = Modifier.size(34.dp).requiredSize(64.dp),
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
            )
            Text(studioLabel, fontFamily = FontFamily.Serif, fontSize = if (large) 18.sp else 26.sp)
        }
        Row(
            Modifier.defaultMinSize(48.dp, 48.dp).testTag("door_journal").semantics { contentDescription = journalLabel }
                .clickable(role = Role.Button, onClick = journal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            Mark(Glyph.Book)
            if (!large) Text(journalLabel, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        RoundAction(Glyph.Settings, R.string.sanctum_instrument_action, "home_settings_button", settings)
    }
}

@Composable
internal fun RoundAction(icon: Glyph, label: Int, tag: String, click: () -> Unit) {
    val name = stringResource(label)
    Box(
        Modifier.size(if (icon == Glyph.Settings) 50.dp else 60.dp)
            .clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .testTag(tag).semantics { contentDescription = name }.clickable(role = Role.Button, onClick = click),
        contentAlignment = Alignment.Center,
    ) { Mark(icon) }
}

@Composable
fun SanctumFaceSelector(selected: SanctumFace, onSelect: (SanctumFace) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val large = isLargeFontScale()
    Row(
        modifier.fillMaxWidth().border(1.dp, colors.outlineVariant, RoundedCornerShape(50)).padding(4.dp)
            .selectableGroup().testTag("sanctum_face_selector").pointerInput(selected) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var delta = Offset.Zero
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        delta = change.position - down.position
                    } while (event.changes.any { it.pressed })
                    if (abs(delta.x) >= 48.dp.toPx() && abs(delta.x) >= 1.5f * abs(delta.y)) {
                        val target = if (delta.x < 0f) SanctumFace.TONIGHT else SanctumFace.SIT
                        if (target != selected) onSelect(target)
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SanctumFace.entries.forEach { face ->
            val active = selected == face
            val sit = face == SanctumFace.SIT
            val ink = if (active) colors.background else colors.onSurfaceVariant
            Surface(
                modifier = Modifier.weight(1f).clip(CircleShape).testTag("sanctum_face_${face.name}")
                    .selectable(active, role = Role.Tab) { onSelect(face) },
                color = if (active) colors.onBackground else Color.Transparent,
            ) {
                Row(
                    Modifier.defaultMinSize(minHeight = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!large) Mark(if (sit) Glyph.Sun else Glyph.Moon, ink)
                    Text(
                        stringResource(if (sit) R.string.sanctum_face_sit else R.string.sanctum_face_tonight),
                        fontSize = 15.sp,
                        color = ink,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FaceTitle(title: String, click: () -> Unit, tag: String) {
    Row(
        Modifier.defaultMinSize(minHeight = 48.dp).testTag(tag).clickable(role = Role.Button, onClick = click),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            title,
            Modifier.weight(1f, fill = false),
            fontSize = 38.sp,
            lineHeight = 45.sp,
            letterSpacing = (-1.6).sp,
            fontFamily = FontFamily.Serif,
            textAlign = TextAlign.Center,
        )
        Mark(Glyph.Down)
    }
}

@Composable
internal fun Subtitle(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        modifier.padding(top = 8.dp),
        fontSize = 14.sp,
        lineHeight = 20.sp,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun StartPill(label: String, click: () -> Unit, modifier: Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = click,
        modifier = modifier.defaultMinSize(minHeight = 60.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = colors.onBackground, contentColor = colors.background),
        shape = RoundedCornerShape(50),
    ) {
        Text(label, Modifier.weight(1f, fill = false).padding(end = 16.dp), fontSize = 17.sp, textAlign = TextAlign.Center)
        Mark(Glyph.Arrow, colors.background)
    }
}
