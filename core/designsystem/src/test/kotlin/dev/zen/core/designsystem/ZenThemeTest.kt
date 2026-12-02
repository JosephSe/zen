package dev.zen.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.ThemeMode
import dev.zen.core.designsystem.theme.NightAmberColorScheme
import dev.zen.core.designsystem.theme.NightAmberZenColors
import dev.zen.core.designsystem.theme.ZenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class ZenThemeTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun nightAmberColors_strictlyEnforceBlackBackgroundZeroBlueAndCappedGreen() {
        assertThat(NightAmberColorScheme.background).isEqualTo(Color.Black)
        assertThat(NightAmberColorScheme.surface).isEqualTo(Color.Black)
        assertThat(NightAmberZenColors.veilBackground).isEqualTo(Color.Black)

        val schemeColors = allColorSchemeColors(NightAmberColorScheme)
        assertThat(schemeColors).hasSize(48)

        val zenColors =
            listOf(
                NightAmberZenColors.veilBackground,
                NightAmberZenColors.veilContent,
                NightAmberZenColors.ringTrack,
                NightAmberZenColors.ringStageProgress,
                NightAmberZenColors.ringSequenceProgress,
                NightAmberZenColors.ringBreathingGlow,
                NightAmberZenColors.stageTimed,
                NightAmberZenColors.stageCount,
                NightAmberZenColors.stageOpenHorizon,
                NightAmberZenColors.amberWarning,
                NightAmberZenColors.cardBorder,
                NightAmberZenColors.recessedWell,
                NightAmberZenColors.amberAccent,
                NightAmberZenColors.indigoAccent,
                NightAmberZenColors.hypnoAwake,
                NightAmberZenColors.hypnoRem,
                NightAmberZenColors.hypnoLight,
                NightAmberZenColors.hypnoDeep,
            )

        (schemeColors + zenColors).forEach { color ->
            assertZeroBlueCappedGreen(color)
        }
    }

    @Test
    fun zenTheme_autoNightAmberAt2200RendersPureBlackAndZeroBlue() {
        var observedScheme: ColorScheme? = null
        var observedIsNightAmber: Boolean? = null

        composeTestRule.setContent {
            ZenTheme(
                themeMode = ThemeMode.CALM_DARK,
                autoNightAmber = true,
                localTime = LocalTime.of(22, 0),
            ) {
                observedScheme = MaterialTheme.colorScheme
                observedIsNightAmber = ZenTheme.colors.isNightAmber
            }
        }

        composeTestRule.waitForIdle()
        assertThat(observedIsNightAmber).isTrue()
        val scheme = requireNotNull(observedScheme)
        assertThat(scheme.background).isEqualTo(Color.Black)
        val renderedColors = allColorSchemeColors(scheme)
        assertThat(renderedColors).hasSize(48)
        renderedColors.forEach { color ->
            assertZeroBlueCappedGreen(color)
        }
    }

    private fun allColorSchemeColors(scheme: ColorScheme): List<Color> = listOf(
        scheme.primary,
        scheme.onPrimary,
        scheme.primaryContainer,
        scheme.onPrimaryContainer,
        scheme.secondary,
        scheme.onSecondary,
        scheme.secondaryContainer,
        scheme.onSecondaryContainer,
        scheme.tertiary,
        scheme.onTertiary,
        scheme.tertiaryContainer,
        scheme.onTertiaryContainer,
        scheme.background,
        scheme.onBackground,
        scheme.surface,
        scheme.onSurface,
        scheme.surfaceVariant,
        scheme.onSurfaceVariant,
        scheme.surfaceDim,
        scheme.surfaceBright,
        scheme.surfaceContainerLowest,
        scheme.surfaceContainerLow,
        scheme.surfaceContainer,
        scheme.surfaceContainerHigh,
        scheme.surfaceContainerHighest,
        scheme.outline,
        scheme.outlineVariant,
        scheme.error,
        scheme.onError,
        scheme.errorContainer,
        scheme.onErrorContainer,
        scheme.inverseSurface,
        scheme.inverseOnSurface,
        scheme.inversePrimary,
        scheme.scrim,
        scheme.surfaceTint,
        scheme.primaryFixed,
        scheme.primaryFixedDim,
        scheme.onPrimaryFixed,
        scheme.onPrimaryFixedVariant,
        scheme.secondaryFixed,
        scheme.secondaryFixedDim,
        scheme.onSecondaryFixed,
        scheme.onSecondaryFixedVariant,
        scheme.tertiaryFixed,
        scheme.tertiaryFixedDim,
        scheme.onTertiaryFixed,
        scheme.onTertiaryFixedVariant,
    )

    private fun assertZeroBlueCappedGreen(color: Color) {
        val argb = color.toArgb()
        val alpha = (argb ushr 24) and 0xFF
        val green = (argb ushr 8) and 0xFF
        val blue = argb and 0xFF
        assertThat(alpha).isEqualTo(0xFF)
        assertThat(blue).isEqualTo(0)
        assertThat(green).isAtMost(0x5A)
    }

    @Test
    fun zenTheme_tabularNumsAppliedToTimerTypography() {
        var fontFeatures: String? = null
        composeTestRule.setContent {
            ZenTheme {
                fontFeatures = ZenTheme.typographyTokens.timerHero.fontFeatureSettings
            }
        }
        composeTestRule.waitForIdle()
        assertThat(fontFeatures).isEqualTo("tnum")
    }
}
