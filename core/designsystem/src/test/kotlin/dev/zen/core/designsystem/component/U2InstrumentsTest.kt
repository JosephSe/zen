package dev.zen.core.designsystem.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.zen.core.common.LightPolicy
import dev.zen.core.common.PranicWaveTiming
import dev.zen.core.designsystem.theme.ZenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class U2InstrumentsTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun sequenceScore_rendersAllFourGeometriesAndDeltasWithoutExpanding108Rounds() {
        val items =
            listOf(
                ScoreItem.Timed("t1", "Prepare", "2 min", 120L, previousDurationLabel = "3 min"),
                ScoreItem.Count("c1", "Spinal breath", 24, "24 breaths", previousCountLabel = "12 breaths", hasWave = true),
                ScoreItem.Repeat(
                    id = "r1",
                    name = "Kriya Rounds",
                    rounds = 108,
                    stepLines = listOf("Vishuddhi · 10 s", "Nabhi · 30 s"),
                    breakLabel = "Break · 5 s",
                    totalLabel = "1 h 20 min total",
                    unchangedNote = "Repeat stays as saved",
                ),
                ScoreItem.OpenHorizon("o1", "Paravastha", "min 5 min → open"),
            )

        composeTestRule.setContent {
            ZenTheme {
                SequenceScore(items = items)
            }
        }

        composeTestRule.onNodeWithTag("sequence_score").assertIsDisplayed()
        composeTestRule.onNodeWithText("24 breaths").assertIsDisplayed()
        composeTestRule.onNodeWithText("×108").assertIsDisplayed()
        composeTestRule.onNodeWithText("min 5 min → open").assertIsDisplayed()
        composeTestRule.onNodeWithText("Repeat stays as saved").assertIsDisplayed()
    }

    @Test
    fun sessionAperture_inNightSafePolicy_hasZeroBlueAndGreenAtMost90() {
        var rootView: View? = null
        composeTestRule.setContent {
            rootView = LocalView.current
            ZenTheme(lightPolicy = LightPolicy.NIGHT_SAFE, reducedMotion = true) {
                Box(
                    modifier =
                    Modifier
                        .size(220.dp)
                        .background(MaterialTheme.colorScheme.background)
                        .testTag("aperture_night_root"),
                ) {
                    SessionAperture(
                        spec = ApertureSpec.Timed(progress = 0.6f, waveElevation = 0.7f),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val view = requireNotNull(rootView)
        val bitmap = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        composeTestRule.runOnUiThread { view.draw(Canvas(bitmap)) }

        var maxBlue = 0
        var maxGreen = 0
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val b = pixel and 0xFF
                val g = (pixel shr 8) and 0xFF
                if (b > maxBlue) maxBlue = b
                if (g > maxGreen) maxGreen = g
            }
        }
        assertWithMessage("Night-safe SessionAperture must emit zero blue").that(maxBlue).isEqualTo(0)
        assertWithMessage("Night-safe SessionAperture green must stay <= 90").that(maxGreen).isAtMost(90)
    }

    @Test
    fun waveSculptorMath_preservesInhaleExhaleRatioAndComputesMonotonicElevation() {
        val initial = PranicWaveTiming(inhaleMs = 8_000L, crownHoldMs = 2_000L, exhaleMs = 12_000L, rootHoldMs = 1_000L, lengtheningPctPerSixCycles = 0f, maxScaleFactor = 1f)
        val linked = WaveSculptorMath.applyInhaleChange(initial, newInhaleMs = 10_000L, linkRatio = true)
        assertThat(linked.inhaleMs).isEqualTo(10_000L)
        assertThat(linked.exhaleMs).isEqualTo(15_000L)
        assertThat(linked.crownHoldMs).isEqualTo(2_000L) // Holds are never inferred or altered.

        val unlinked = WaveSculptorMath.applyInhaleChange(initial, newInhaleMs = 10_000L, linkRatio = false)
        assertThat(unlinked.exhaleMs).isEqualTo(12_000L)

        // Elevation rises smoothly from 0 at root to 1 at crown and returns to 0 at base rest.
        assertThat(WaveSculptorMath.elevationAt(initial, 0L)).isWithin(0.01f).of(0f)
        assertThat(WaveSculptorMath.elevationAt(initial, 4_000L)).isWithin(0.02f).of(0.5f)
        assertThat(WaveSculptorMath.elevationAt(initial, 8_500L)).isWithin(0.01f).of(1f)
        assertThat(WaveSculptorMath.elevationAt(initial, 22_500L)).isWithin(0.01f).of(0f)
    }

    @Test
    fun waveSculptorCanvas_rendersAtDoubleFontScaleWithPitchLabels() {
        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                ZenTheme {
                    WaveSculptorCanvas(
                        timing = PranicWaveTiming(inhaleMs = 8_000L, crownHoldMs = 2_000L, exhaleMs = 8_000L, rootHoldMs = 1_000L, lengtheningPctPerSixCycles = 2f, maxScaleFactor = 1.3f),
                        linkInhaleExhale = true,
                        onTimingChange = {},
                        showEvolutionGhost = true,
                        previewElapsedMs = 4_000L,
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("wave_sculptor_canvas").assertIsDisplayed()
        composeTestRule.onNodeWithText("216 Hz").assertIsDisplayed()
        composeTestRule.onNodeWithText("144 Hz").assertIsDisplayed()
    }
}
