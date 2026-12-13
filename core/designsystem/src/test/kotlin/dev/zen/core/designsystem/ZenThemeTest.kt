package dev.zen.core.designsystem

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.zen.core.common.LightPolicy
import dev.zen.core.common.ThemeMode
import dev.zen.core.designsystem.component.InstrumentAxis
import dev.zen.core.designsystem.component.PrimaryAction
import dev.zen.core.designsystem.component.QuietHeader
import dev.zen.core.designsystem.theme.CalmDarkColorScheme
import dev.zen.core.designsystem.theme.CalmLightColorScheme
import dev.zen.core.designsystem.theme.DAY_TO_NIGHT_FADE_TO_BLACK_MS
import dev.zen.core.designsystem.theme.DAY_TO_NIGHT_REVEAL_MS
import dev.zen.core.designsystem.theme.NightAmberColorScheme
import dev.zen.core.designsystem.theme.NightAmberZenColors
import dev.zen.core.designsystem.theme.NightSafeAccent
import dev.zen.core.designsystem.theme.NightSafeHairline
import dev.zen.core.designsystem.theme.NightSafePrimaryText
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.wcagContrastRatio
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZenThemeTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun nightAmberColors_strictlyEnforceBlackBackgroundZeroBlueAndCappedGreen() {
        assertThat(NightAmberColorScheme.background).isEqualTo(Color.Black)
        assertThat(NightAmberColorScheme.surface).isEqualTo(Color.Black)
        assertThat(NightAmberColorScheme.onBackground).isEqualTo(NightSafePrimaryText)
        assertThat(NightAmberColorScheme.primary).isEqualTo(NightSafeAccent)
        assertThat(NightAmberColorScheme.outlineVariant).isEqualTo(NightSafeHairline)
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
                NightAmberZenColors.hairline,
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
    fun nightSafeAndDayPalettes_meetWcagContrastTargets() {
        // Plan 0004 §3.1, §9.1: >= 4.5:1 for normal text, >= 3.0:1 for essential graphical controls.
        val nightPairs45 =
            listOf(
                "onBackground/background" to (NightAmberColorScheme.onBackground to NightAmberColorScheme.background),
                "onSurface/surface" to (NightAmberColorScheme.onSurface to NightAmberColorScheme.surface),
                "onSurfaceVariant/surface" to (NightAmberColorScheme.onSurfaceVariant to NightAmberColorScheme.surface),
                "onSurface/surfaceContainerHighest" to (NightAmberColorScheme.onSurface to NightAmberColorScheme.surfaceContainerHighest),
                "onPrimary/primary" to (NightAmberColorScheme.onPrimary to NightAmberColorScheme.primary),
                "onPrimaryContainer/primaryContainer" to (NightAmberColorScheme.onPrimaryContainer to NightAmberColorScheme.primaryContainer),
                "onSecondaryContainer/secondaryContainer" to (NightAmberColorScheme.onSecondaryContainer to NightAmberColorScheme.secondaryContainer),
                "onTertiaryContainer/tertiaryContainer" to (NightAmberColorScheme.onTertiaryContainer to NightAmberColorScheme.tertiaryContainer),
                "error/background" to (NightAmberColorScheme.error to NightAmberColorScheme.background),
                "onError/error" to (NightAmberColorScheme.onError to NightAmberColorScheme.error),
                "onErrorContainer/errorContainer" to (NightAmberColorScheme.onErrorContainer to NightAmberColorScheme.errorContainer),
            )
        nightPairs45.forEach { (label, pair) ->
            assertWithMessage(label).that(wcagContrastRatio(pair.first, pair.second)).isAtLeast(4.5)
        }

        assertThat(wcagContrastRatio(NightAmberColorScheme.outline, NightAmberColorScheme.background)).isAtLeast(3.0)
        assertThat(wcagContrastRatio(NightAmberColorScheme.primary, NightAmberColorScheme.background)).isAtLeast(3.0)

        // Day dark & light readable pairs.
        assertThat(wcagContrastRatio(CalmDarkColorScheme.onBackground, CalmDarkColorScheme.background)).isAtLeast(4.5)
        assertThat(wcagContrastRatio(CalmDarkColorScheme.onPrimary, CalmDarkColorScheme.primary)).isAtLeast(4.5)
        assertThat(wcagContrastRatio(CalmLightColorScheme.onBackground, CalmLightColorScheme.background)).isAtLeast(4.5)
        assertThat(wcagContrastRatio(CalmLightColorScheme.onPrimary, CalmLightColorScheme.primary)).isAtLeast(4.5)
    }

    @Test
    fun zenTheme_autoNightAmberAt2200RendersPureBlackAndZeroBlue() {
        var observedScheme: ColorScheme? = null
        var observedIsNightAmber: Boolean? = null
        var observedPolicy: LightPolicy? = null

        composeTestRule.setContent {
            ZenTheme(
                themeMode = ThemeMode.CALM_DARK,
                autoNightAmber = true,
                localTime = LocalTime.of(22, 0),
            ) {
                observedScheme = MaterialTheme.colorScheme
                observedIsNightAmber = ZenTheme.colors.isNightAmber
                observedPolicy = ZenTheme.lightPolicy
            }
        }

        composeTestRule.waitForIdle()
        assertThat(observedIsNightAmber).isTrue()
        assertThat(observedPolicy).isEqualTo(LightPolicy.NIGHT_SAFE)
        val scheme = requireNotNull(observedScheme)
        assertThat(scheme.background).isEqualTo(Color.Black)
        val renderedColors = allColorSchemeColors(scheme)
        assertThat(renderedColors).hasSize(48)
        renderedColors.forEach { color ->
            assertZeroBlueCappedGreen(color)
        }
    }

    @Test
    fun rasterCheck_nightSafeFrameHasZeroBlueAndCappedGreen_andBlackFrameIsAllZero() {
        var rootView: View? = null
        var policy by mutableStateOf(LightPolicy.NIGHT_SAFE)

        composeTestRule.setContent {
            rootView = LocalView.current
            ZenTheme(
                themeMode = ThemeMode.DYNAMIC,
                lightPolicy = policy,
                reducedMotion = true,
            ) {
                NightRasterProbe()
            }
        }
        composeTestRule.waitForIdle()

        val nightBitmap = rasterizeView(requireNotNull(rootView))
        assertNightSafeRaster(nightBitmap, requireVisibleAmberContent = true)

        policy = LightPolicy.BLACK
        composeTestRule.waitForIdle()

        val blackBitmap = rasterizeView(requireNotNull(rootView))
        assertPureBlackRaster(blackBitmap)
    }

    @Test
    fun rasterCheck_dayToNightTransitionFadesThroughBlackWithoutLeakingBlueOrWhite() {
        composeTestRule.mainClock.autoAdvance = false
        var rootView: View? = null
        var policy by mutableStateOf(LightPolicy.DAY)

        composeTestRule.setContent {
            rootView = LocalView.current
            ZenTheme(
                themeMode = ThemeMode.SYSTEM,
                autoNightAmber = false,
                lightPolicy = policy,
                reducedMotion = false,
            ) {
                NightRasterProbe()
            }
        }
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()

        // Switch from daytime light/dark to NIGHT_SAFE: 120 ms fade to black, swap at black, 180 ms reveal.
        composeTestRule.runOnUiThread {
            policy = LightPolicy.NIGHT_SAFE
            Snapshot.sendApplyNotifications()
        }
        // Frame 1 recomposes and launches the transition effect; Frame 2 records t0=0 of the 120 ms fade.
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(DAY_TO_NIGHT_FADE_TO_BLACK_MS.toLong())

        val blackMidpointBitmap = rasterizeView(requireNotNull(rootView))
        assertPureBlackRaster(blackMidpointBitmap)

        // Mid-reveal (halfway through 180 ms): already swapped to closed Night-safe under black veil.
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy((DAY_TO_NIGHT_REVEAL_MS / 2).toLong())
        val midRevealBitmap = rasterizeView(requireNotNull(rootView))
        assertNightSafeRaster(midRevealBitmap, requireVisibleAmberContent = true)

        // Settled Night-safe frame after full 180 ms reveal.
        composeTestRule.mainClock.advanceTimeBy(DAY_TO_NIGHT_REVEAL_MS.toLong())
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()
        val settledBitmap = rasterizeView(requireNotNull(rootView))
        assertNightSafeRaster(settledBitmap, requireVisibleAmberContent = true)
    }

    @Test
    fun dayToNightSwitch_respectsReducedMotionWithoutAnimationDelay() {
        var rootView: View? = null
        var policy by mutableStateOf(LightPolicy.DAY)

        composeTestRule.setContent {
            rootView = LocalView.current
            ZenTheme(
                themeMode = ThemeMode.SYSTEM,
                autoNightAmber = false,
                lightPolicy = policy,
                reducedMotion = true,
            ) {
                NightRasterProbe()
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.runOnUiThread {
            policy = LightPolicy.NIGHT_SAFE
            Snapshot.sendApplyNotifications()
        }
        // Single recomposition frame without advancing 300 ms of transition clock: immediate Night-safe swap.
        composeTestRule.mainClock.advanceTimeByFrame()

        val immediateBitmap = rasterizeView(requireNotNull(rootView))
        assertNightSafeRaster(immediateBitmap, requireVisibleAmberContent = true)
        composeTestRule.mainClock.autoAdvance = true
    }

    @Test
    fun zenTheme_tabularNumsAndPolicyTypographyApplied() {
        var dayTitleSize = 0f
        var nightTitleSize = 0f
        var numericFeatures: String? = null
        var policy by mutableStateOf(LightPolicy.DAY)

        composeTestRule.setContent {
            ZenTheme(lightPolicy = policy, reducedMotion = true) {
                if (policy == LightPolicy.DAY) {
                    dayTitleSize = ZenTheme.typographyTokens.sanctumTitle.fontSize.value
                } else {
                    nightTitleSize = ZenTheme.typographyTokens.sanctumTitle.fontSize.value
                    numericFeatures = ZenTheme.typographyTokens.numericFocus.fontFeatureSettings
                }
            }
        }
        composeTestRule.waitForIdle()

        policy = LightPolicy.NIGHT_SAFE
        composeTestRule.waitForIdle()

        assertThat(dayTitleSize).isEqualTo(28f)
        assertThat(nightTitleSize).isEqualTo(24f)
        assertThat(numericFeatures).isEqualTo("tnum")
    }

    @Composable
    private fun NightRasterProbe() {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                QuietHeader(
                    title = "Tonight",
                    subtitle = "Closed night composition",
                    actionLabel = "Instrument",
                    onActionClick = {},
                )
                InstrumentAxis()
                FilterChip(
                    selected = true,
                    onClick = {},
                    label = { Text("Selected mode") },
                )
                Switch(checked = true, onCheckedChange = {})
                OutlinedTextField(
                    value = TextFieldValue(text = "What remains", selection = TextRange(0, 4)),
                    onValueChange = {},
                    label = { Text("Recall") },
                )
                PrimaryAction(
                    text = "Use daytime light",
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                )
                Snackbar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Text("Saved locally")
                }
            }
        }
    }

    private fun rasterizeView(view: View): Bitmap {
        val width = view.width.coerceAtLeast(360)
        val height = view.height.coerceAtLeast(640)
        if (view.width == 0 || view.height == 0) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, width, height)
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.BLACK)
        view.draw(canvas)
        return bitmap
    }

    private fun assertNightSafeRaster(bitmap: Bitmap, requireVisibleAmberContent: Boolean) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        var maxRed = 0
        var maxGreen = 0
        var maxBlue = 0
        for (argb in pixels) {
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            if (r > maxRed) maxRed = r
            if (g > maxGreen) maxGreen = g
            if (b > maxBlue) maxBlue = b
        }
        assertWithMessage("Night-safe raster max blue channel").that(maxBlue).isEqualTo(0)
        assertWithMessage("Night-safe raster max green channel").that(maxGreen).isAtMost(90)
        if (requireVisibleAmberContent) {
            assertWithMessage("Night-safe raster must render visible amber pixels").that(maxRed).isGreaterThan(0)
        }
    }

    private fun assertPureBlackRaster(bitmap: Bitmap) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (i in pixels.indices) {
            val rgb = pixels[i] and 0x00FFFFFF
            if (rgb != 0) {
                throw AssertionError(
                    "Expected pure #000000 pixel at index $i (${i % bitmap.width}, ${i / bitmap.width}) but found #${rgb.toString(16)}",
                )
            }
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
}
