package dev.zen.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.zen.core.common.LightPolicy
import dev.zen.core.designsystem.R

val JetBrainsMonoFamily: FontFamily =
    FontFamily(
        Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
        Font(R.font.jetbrains_mono_medium, FontWeight.SemiBold),
    )

val SpaceGroteskFamily: FontFamily =
    FontFamily(
        Font(R.font.space_grotesk_medium, FontWeight.Normal),
        Font(R.font.space_grotesk_medium, FontWeight.Medium),
        Font(R.font.space_grotesk_semibold, FontWeight.SemiBold),
        Font(R.font.space_grotesk_semibold, FontWeight.Bold),
    )

val InterFamily: FontFamily =
    FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_semibold, FontWeight.Bold),
    )

fun TextStyle.tabularNums(): TextStyle = copy(fontFeatureSettings = "tnum")

val ZenTypography =
    Typography(
        displayLarge =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 56.sp,
            lineHeight = 64.sp,
            letterSpacing = (-1.5).sp,
            fontFeatureSettings = "tnum",
        ),
        displayMedium =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 42.sp,
            lineHeight = 48.sp,
            letterSpacing = (-1.0).sp,
            fontFeatureSettings = "tnum",
        ),
        headlineLarge =
        TextStyle(
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.25).sp,
        ),
        headlineMedium =
        TextStyle(
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            letterSpacing = (-0.2).sp,
        ),
        headlineSmall =
        TextStyle(
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 20.sp,
            lineHeight = 28.sp,
        ),
        titleLarge =
        TextStyle(
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 20.sp,
            lineHeight = 28.sp,
        ),
        titleMedium =
        TextStyle(
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.1.sp,
        ),
        titleSmall =
        TextStyle(
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp,
        ),
        bodyLarge =
        TextStyle(
            fontFamily = InterFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.15.sp,
        ),
        bodyMedium =
        TextStyle(
            fontFamily = InterFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            letterSpacing = 0.15.sp,
        ),
        bodySmall =
        TextStyle(
            fontFamily = InterFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.2.sp,
        ),
        labelLarge =
        TextStyle(
            fontFamily = InterFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.2.sp,
        ),
        labelMedium =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.8.sp,
            fontFeatureSettings = "tnum",
        ),
        labelSmall =
        TextStyle(
            fontFamily = InterFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            letterSpacing = 1.2.sp,
        ),
    )

@Immutable
data class ZenTypographyTokens(
    /** Plan 0004 §3.1 Title: Space Grotesk Medium 28/34 sp (Day), 24/30 sp (Night-safe), sentence case. */
    val sanctumTitle: TextStyle =
        TextStyle(
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 28.sp,
            lineHeight = 34.sp,
        ),
    /** Plan 0004 §3.1 Numeric focus: JetBrains Mono Regular 40/48 sp (Day), 32/40 sp (Night-safe), `tnum`. */
    val numericFocus: TextStyle =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 40.sp,
            lineHeight = 48.sp,
            fontFeatureSettings = "tnum",
        ),
    /** Plan 0004 §3.1 Secondary readable text: Inter 15/22 sp. */
    val secondaryReadable: TextStyle =
        TextStyle(
            fontFamily = InterFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp,
        ),
    /** Plan 0004 §3.1 Instrument labels: Inter Medium 13/18 sp (Day), 14/20 sp (Night-safe). */
    val instrumentLabel: TextStyle =
        TextStyle(
            fontFamily = InterFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        ),
    val timerHero: TextStyle =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 52.sp,
            lineHeight = 60.sp,
            letterSpacing = (-1.2).sp,
            fontFeatureSettings = "tnum",
        ),
    val timerMedium: TextStyle =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 36.sp,
            lineHeight = 42.sp,
            letterSpacing = (-0.8).sp,
            fontFeatureSettings = "tnum",
        ),
    val timerCompact: TextStyle =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontFeatureSettings = "tnum",
        ),
    val countReadout: TextStyle =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 42.sp,
            lineHeight = 48.sp,
            fontFeatureSettings = "tnum",
        ),
    val cadenceMetric: TextStyle =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 22.sp,
            lineHeight = 26.sp,
            letterSpacing = 0.8.sp,
            fontFeatureSettings = "tnum",
        ),
    val labelMono: TextStyle =
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.9.sp,
            fontFeatureSettings = "tnum",
        ),
    val labelStatus: TextStyle =
        TextStyle(
            fontFamily = InterFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            letterSpacing = 1.2.sp,
        ),
) {
    companion object {
        fun forLightPolicy(policy: LightPolicy): ZenTypographyTokens = when (policy) {
            LightPolicy.DAY -> ZenTypographyTokens()

            LightPolicy.NIGHT_SAFE, LightPolicy.BLACK ->
                ZenTypographyTokens(
                    sanctumTitle =
                    TextStyle(
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                    ),
                    numericFocus =
                    TextStyle(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 32.sp,
                        lineHeight = 40.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    instrumentLabel =
                    TextStyle(
                        fontFamily = InterFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    ),
                )
        }
    }
}

val LocalZenTypography = staticCompositionLocalOf { ZenTypographyTokens() }
