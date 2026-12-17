package dev.zen.feature.sequences.ui.start

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.database.ZenDatabase
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.feature.sequences.data.SequenceTemplates
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.DepthChange
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceSummary
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Duration.Companion.minutes

/** The Start sheet on a small (360×640 dp) phone at 200 % font, with a long Sadhana plan. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class StartDepthSheetTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test fun groundSetupAlwaysOffersFallbackWithoutStarting() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ZenDatabase::class.java).build()
        val visible = mutableStateOf(true)
        val access = GroundAccess(db.sequenceDao(), FakeHapticCuePlayer()) { _, _, _ -> error("Fallback must not arm") }
        val practice = SequenceTemplates.kriyaSadhana()
        try {
            composeTestRule.setContent {
                ZenTheme {
                    if (visible.value) GroundSetup(practice, SadhanaDepth.DAILY, access) { visible.value = false }
                }
            }
            composeTestRule.onNodeWithText("Pause at the next boundary").performScrollTo().performClick()
            composeTestRule.onNodeWithText("Use taps/Volume Down instead").assertIsDisplayed().performClick()
            composeTestRule.runOnIdle { assertThat(visible.value).isFalse() }
        } finally {
            db.close()
        }
    }

    @Test fun numericArrivalIsOptionalAndPrivateByDefault() {
        var chosen: ArrivalPreludePlan? = null
        composeTestRule.setContent {
            ZenTheme { ArrivalDialog(onDismiss = {}, onPlan = { chosen = it }) }
        }
        with(composeTestRule) {
            onNodeWithText("Enter cycle duration").performClick()
            onNode(hasSetTextAction()).performTextInput("8.5")
            onNodeWithText("Preview").performClick()
            onNodeWithText("Keep with sit").assertIsOff()
            onNodeWithText("Use suggestion").performScrollTo().performClick()
            runOnIdle {
                assertThat(chosen?.wave?.cycleMs).isEqualTo(8500L)
                assertThat(chosen?.retained).isNull()
            }
            onNodeWithText("Keep with sit").performScrollTo().performClick()
            onNodeWithText("Use suggestion").performScrollTo().performClick()
            runOnIdle { assertThat(chosen?.retained?.cycleMs).isEqualTo(8500L) }
        }
    }

    private val manyChanges: List<DepthChange> = (0 until 20).map { DepthChange.Length(it, "Stage ${it + 1}", 10.minutes, 15.minutes) }

    private fun previews(): List<DepthPreview> = SadhanaDepth.entries.map { depth ->
        DepthPreview(depth, SequenceSummary(total = 90.minutes, isEstimate = false, endsOpen = true, stageCount = 20), if (depth == SadhanaDepth.DAILY) emptyList() else manyChanges)
    }

    // A long plan at a large font pushed Start below the screen, where nothing could reach it.
    @Test
    fun startStaysOnScreenAndWorks_withALongPlanAtDoubleFontScale() {
        var started: SadhanaDepth? = null
        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                ZenTheme {
                    StartDepthContent(sequenceName = "Kriya Sadhana", previews = previews(), onStart = { started = it })
                }
            }
        }
        composeTestRule.onNodeWithTag("depth_DEEP").performClick()

        val root = composeTestRule.onRoot().getUnclippedBoundsInRoot()
        val start = composeTestRule.onNodeWithTag("start_sheet_start")
        start.assertIsDisplayed()
        assertThat(start.getUnclippedBoundsInRoot().bottom).isAtMost(root.bottom)
        start.performClick()
        assertThat(started).isEqualTo(SadhanaDepth.DEEP)
    }

    @Test
    fun atDoubleFontScale_theDepthsStack_insteadOfClippingSideBySide() {
        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                ZenTheme { StartDepthContent(sequenceName = "Kriya Sadhana", previews = previews(), onStart = {}) }
            }
        }
        val tops = SadhanaDepth.entries.map { composeTestRule.onNodeWithTag("depth_${it.name}").getUnclippedBoundsInRoot().top }
        assertThat(tops).isInStrictOrder()
    }
}
