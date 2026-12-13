package dev.zen.core.designsystem.theme

import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zen.core.common.LightPolicy

object ZenDimens {
    val MinTouchTarget = 48.dp
    val NightTouchTarget = 56.dp
    val PrimaryTouchTarget = 64.dp
    val ScreenPadding = 24.dp
    val NightScreenPadding = 28.dp
    val CardSpacing = 12.dp
    val SectionSpacing = 32.dp
}

/** Policy-aware spacing and target geometry (plan 0004 §3.1, U1.2). */
@Immutable
data class ZenSpacingTokens(
    val pageGutter: Dp,
    val groupSpacing: Dp,
    val largeGroupSpacing: Dp,
    val minControlHeight: Dp,
    val standardControlHeight: Dp,
    val primaryControlHeight: Dp,
) {
    companion object {
        val Day =
            ZenSpacingTokens(
                pageGutter = 24.dp,
                groupSpacing = 32.dp,
                largeGroupSpacing = 48.dp,
                minControlHeight = 48.dp,
                standardControlHeight = 56.dp,
                primaryControlHeight = 56.dp,
            )

        val NightSafe =
            ZenSpacingTokens(
                pageGutter = 28.dp,
                groupSpacing = 48.dp,
                largeGroupSpacing = 64.dp,
                minControlHeight = 56.dp,
                standardControlHeight = 56.dp,
                primaryControlHeight = 64.dp,
            )

        val Black =
            ZenSpacingTokens(
                pageGutter = 0.dp,
                groupSpacing = 0.dp,
                largeGroupSpacing = 0.dp,
                minControlHeight = 56.dp,
                standardControlHeight = 56.dp,
                primaryControlHeight = 64.dp,
            )

        fun forLightPolicy(policy: LightPolicy): ZenSpacingTokens = when (policy) {
            LightPolicy.DAY -> Day
            LightPolicy.NIGHT_SAFE -> NightSafe
            LightPolicy.BLACK -> Black
        }
    }
}

val LocalZenSpacing = staticCompositionLocalOf { ZenSpacingTokens.Day }

fun Modifier.zenMinTouchTarget(minSize: Dp = ZenDimens.MinTouchTarget): Modifier = sizeIn(
    minWidth = minSize,
    minHeight = minSize,
)
