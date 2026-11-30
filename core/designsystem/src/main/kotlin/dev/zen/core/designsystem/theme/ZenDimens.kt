package dev.zen.core.designsystem.theme

import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

object ZenDimens {
    val MinTouchTarget = 48.dp
    val ScreenPadding = 20.dp
    val CardSpacing = 12.dp
    val SectionSpacing = 24.dp
}

fun Modifier.zenMinTouchTarget(): Modifier = sizeIn(
    minWidth = ZenDimens.MinTouchTarget,
    minHeight = ZenDimens.MinTouchTarget,
)
