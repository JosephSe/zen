package dev.zen.feature.sequences.ui.session

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.testing.SessionFixtures.count
import dev.zen.feature.sequences.testing.SessionFixtures.open
import dev.zen.feature.sequences.testing.SessionFixtures.plan
import dev.zen.feature.sequences.testing.SessionFixtures.timed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** M6 TalkBack + 200% font-scale pass on a small (360×640 dp) phone. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class SessionScreenAccessibilityTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun show(
        model: SessionScreenModel,
        fontScale: Float = 1f,
        onCountTap: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ZenTheme {
                    SessionScreen(
                        model = model,
                        veilEnabled = false,
                        dimAfterSeconds = 10,
                        onTogglePause = {},
                        onSkip = {},
                        onEnd = {},
                        onCountTap = onCountTap,
                    )
                }
            }
        }
    }

    private fun DpRect.contains(inner: DpRect) = inner.left >= left && inner.top >= top && inner.right <= right && inner.bottom <= bottom

    @Test
    fun doubleFontScale_keepsEveryControlOnScreenAndTheReadoutInsideTheRing() {
        val runtime = SessionTimeline.start(plan(timed(2.hours)), 0L, 0L).runtime
        show(SessionScreenModel.from(runtime, 0L), fontScale = 2f)

        val root = composeTestRule.onRoot().getUnclippedBoundsInRoot()
        listOf("session_stage_label", "session_ring", "session_pause", "session_skip", "session_end").forEach { tag ->
            val node = composeTestRule.onNodeWithTag(tag)
            node.assertIsDisplayed()
            assertThat(root.contains(node.getUnclippedBoundsInRoot())).isTrue()
        }
        val ring = composeTestRule.onNodeWithTag("session_ring").getUnclippedBoundsInRoot()
        val readout = composeTestRule.onNodeWithTag("session_readout").getUnclippedBoundsInRoot()
        assertThat(ring.contains(readout)).isTrue()
    }

    @Test
    fun stageLabel_isAPoliteLiveRegion() {
        val runtime = SessionTimeline.start(plan(timed(1.minutes), open(5.minutes)), 0L, 0L).runtime
        show(SessionScreenModel.from(runtime, 0L))

        composeTestRule
            .onNodeWithTag("session_stage_label")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test
    fun countCanvas_describesItselfAndCountsViaTheClickAction() {
        var taps = 0
        val runtime = SessionTimeline.start(plan(count(5), timed(1.minutes)), 0L, 0L).runtime
        show(SessionScreenModel.from(runtime, 0L), onCountTap = { taps++ })

        val canvas = composeTestRule.onNodeWithTag("session_canvas")
        canvas.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf("Tap anywhere or press Volume Down per breath"),
            ),
        )
        canvas.performSemanticsAction(SemanticsActions.OnClick)
        assertThat(taps).isEqualTo(1)
    }
}
