package dev.zen.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.LightPolicy
import dev.zen.core.designsystem.theme.ZenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SanctumPrimitivesTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun quietHeaderPrimaryActionAndInstrumentAxis_honorDayAndNightTargetSizesAnd1PxAxis() {
        var backClicks = 0
        var actionClicks = 0
        var primaryClicks = 0

        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1f)) {
                ZenTheme(lightPolicy = LightPolicy.NIGHT_SAFE, reducedMotion = true) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        QuietHeader(
                            title = "Settings",
                            onNavigateBack = { backClicks++ },
                            backContentDescription = "Back",
                            backTestTag = "header_back",
                            actionLabel = "Sovereignty & light",
                            onActionClick = { actionClicks++ },
                            actionTestTag = "header_action",
                        )
                        InstrumentAxis(modifier = Modifier.testTag("axis_1px"))
                        PrimaryAction(
                            text = "Use daytime light",
                            onClick = { primaryClicks++ },
                            modifier = Modifier.fillMaxWidth().testTag("primary_cta"),
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithText("Settings")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeTestRule.onNodeWithTag("header_back").assertHeightIsAtLeast(56.dp).performClick()
        composeTestRule.onNodeWithTag("header_action").assertHeightIsAtLeast(56.dp).performClick()
        composeTestRule.onNodeWithTag("primary_cta").assertHeightIsAtLeast(64.dp).performClick()

        // At density = 2f, 1 physical pixel is 0.5 dp -> 1.0 px in root bounds.
        val axisBounds = composeTestRule.onNodeWithTag("axis_1px").fetchSemanticsNode().boundsInRoot
        assertThat(axisBounds.height).isWithin(0.01f).of(1f)
        assertThat(backClicks).isEqualTo(1)
        assertThat(actionClicks).isEqualTo(1)
        assertThat(primaryClicks).isEqualTo(1)
    }

    @Test
    fun primitives_stackWithoutClippingAt200PercentFontScale() {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2.0f)) {
                ZenTheme(lightPolicy = LightPolicy.DAY, reducedMotion = true) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        QuietHeader(
                            title = "Settings",
                            subtitle = "Appearance and privacy",
                            onNavigateBack = {},
                            backContentDescription = "Back",
                            backTestTag = "header_back_200",
                            actionLabel = "Sovereignty & light",
                            onActionClick = {},
                            actionTestTag = "header_action_200",
                        )
                        PrimaryAction(
                            text = "Latch Night-safe light",
                            onClick = {},
                            modifier = Modifier.fillMaxWidth().testTag("primary_200"),
                        )
                    }
                }
            }
        }

        val titleBounds = composeTestRule.onNodeWithText("Settings").fetchSemanticsNode().boundsInRoot
        val actionBounds = composeTestRule.onNodeWithTag("header_action_200").fetchSemanticsNode().boundsInRoot
        // At 200% font scale, trailing action stacks beneath the title row rather than squeezing horizontally.
        assertThat(actionBounds.top).isAtLeast(titleBounds.bottom)
        composeTestRule.onNodeWithTag("primary_200").assertHeightIsAtLeast(56.dp).assertIsDisplayed()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun nightSafeSheet_exposesHeadingContentAndAccessibleDismissInNightSafePolicy() {
        var dismissed = 0

        composeTestRule.setContent {
            ZenTheme(lightPolicy = LightPolicy.NIGHT_SAFE, reducedMotion = true) {
                NightSafeSheet(
                    title = "Sovereignty & light",
                    onDismissRequest = { dismissed++ },
                    dismissLabel = "Close",
                ) {
                    Text("Cloud backup and device transfer are disabled.")
                }
            }
        }

        composeTestRule.onNodeWithText("Sovereignty & light")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeTestRule.onNodeWithText("Cloud backup and device transfer are disabled.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("night_safe_sheet_dismiss").assertHeightIsAtLeast(56.dp).performClick()
        assertThat(dismissed).isEqualTo(1)
    }
}
