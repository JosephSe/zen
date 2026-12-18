package dev.zen.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zen.core.common.LightPolicy
import dev.zen.core.designsystem.theme.CalmDarkColorScheme
import dev.zen.core.designsystem.theme.ZenTheme

val PracticeTitle = TextStyle(
    fontFamily = FontFamily.Serif,
    fontSize = 34.sp,
    lineHeight = 40.sp,
    letterSpacing = (-1).sp,
)

val PracticeHeading = PracticeTitle.copy(fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-.5).sp)

fun TextStyle.practiceDigits() = copy(
    fontFamily = FontFamily.Serif,
    fontWeight = FontWeight.Normal,
    fontFeatureSettings = "tnum",
    letterSpacing = (-1).sp,
)

/** Let long titles wrap instead of clipping the second line at large font sizes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeHeader(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backModifier: Modifier = Modifier,
    titleStyle: TextStyle = if (isLargeFontScale()) PracticeHeading else PracticeTitle,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)
            .defaultMinSize(minHeight = 64.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack, backModifier) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, backLabel)
        }
        Text(
            title,
            Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp).semantics { heading() },
            style = titleStyle,
        )
        actions()
    }
}

/** Running a sit never lights up a paper-colored background. Protected palettes win. */
@Composable
fun ActivePracticeTheme(content: @Composable () -> Unit) {
    val colors = if (ZenTheme.lightPolicy == LightPolicy.DAY) {
        CalmDarkColorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerHigh = Color.Black,
            onBackground = Color(0xFFD8D5CA),
            onSurface = Color(0xFFD8D5CA),
            onSurfaceVariant = Color(0xFFADABA2),
            primary = Color(0xFFD8D5CA),
            onPrimary = Color.Black,
            outline = Color(0xFF615E56),
        )
    } else {
        MaterialTheme.colorScheme
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun PracticeButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = 56.dp),
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = colors.onBackground, contentColor = colors.background),
    ) {
        Text(label, fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun PracticeSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider()
        Text(title, style = PracticeHeading)
        content()
    }
}

@Composable
fun PracticeStops(labels: List<Int>, tags: List<String>, selected: Int, select: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val large = isLargeFontScale()
    val accent = if (colors.background == Color(0xFFF6F3EB)) Color(0xFFBE4926) else colors.onBackground
    val stop: @Composable (Int, Modifier) -> Unit = { i, mod ->
        val active = i == selected
        Column(
            mod.testTag(tags[i]).selectable(active, role = Role.RadioButton) {
                if (!active) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    select(i)
                }
            }.defaultMinSize(minHeight = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically),
        ) {
            Canvas(Modifier.fillMaxWidth().size(18.dp)) {
                if (!large) {
                    for (j in -5..4) {
                        if (j == 0 || (i == 0 && j < 0) || (i == labels.lastIndex && j > 0)) continue
                        val x = center.x + j * size.width / 10
                        drawLine(colors.outlineVariant, Offset(x, 5.dp.toPx()), Offset(x, 13.dp.toPx()), 1.dp.toPx())
                    }
                }
                drawLine(
                    if (active) accent else colors.onSurfaceVariant,
                    Offset(center.x, 0f),
                    Offset(center.x, size.height),
                    (if (active) 3.dp else 1.dp).toPx(),
                )
            }
            Text(
                stringResource(labels[i]),
                fontSize = 15.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) colors.onBackground else colors.onSurfaceVariant,
            )
        }
    }
    if (large) {
        Column(Modifier.selectableGroup()) { labels.indices.forEach { stop(it, Modifier.fillMaxWidth()) } }
    } else {
        Row(Modifier.widthIn(max = 350.dp).fillMaxWidth().selectableGroup()) {
            labels.indices.forEach { stop(it, Modifier.weight(1f)) }
        }
    }
}
