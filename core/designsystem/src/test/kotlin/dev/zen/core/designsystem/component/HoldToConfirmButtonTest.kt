package dev.zen.core.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HoldToConfirmButtonTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun releasingBefore1500ms_cancelsCleanlyWithoutConfirming() {
        var confirmCount = 0
        var cancelCount = 0
        var holdStartCount = 0

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            ZenTheme {
                HoldToConfirmButton(
                    label = "End Sit",
                    onConfirm = { confirmCount++ },
                    onHoldStart = { holdStartCount++ },
                    onHoldCancel = { cancelCount++ },
                )
            }
        }

        val node = composeTestRule.onNodeWithText("End Sit")
        node.assertWidthIsAtLeast(48.dp)
        node.assertHeightIsAtLeast(48.dp)

        node.performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(1_000L)
        node.performTouchInput { up() }
        composeTestRule.mainClock.advanceTimeBy(1_000L)

        assertThat(holdStartCount).isEqualTo(1)
        assertThat(confirmCount).isEqualTo(0)
        assertThat(cancelCount).isEqualTo(1)
    }

    @Test
    fun holdingForFull1500ms_firesOnConfirmWithoutCancel() {
        var confirmCount = 0
        var cancelCount = 0

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            ZenTheme {
                HoldToConfirmButton(
                    label = "Skip Stage",
                    onConfirm = { confirmCount++ },
                    onHoldCancel = { cancelCount++ },
                )
            }
        }

        val node = composeTestRule.onNodeWithText("Skip Stage")
        node.performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(1_550L)

        assertThat(confirmCount).isEqualTo(1)
        assertThat(cancelCount).isEqualTo(0)

        node.performTouchInput { up() }
        composeTestRule.mainClock.advanceTimeBy(100L)
        assertThat(confirmCount).isEqualTo(1)
        assertThat(cancelCount).isEqualTo(0)
    }

    // Disabling restarted the gesture handler, but the ramp ran on in its own scope and still confirmed.
    @Test
    fun disabledMidHold_neverConfirms_andTheHoldIsCancelledAndCleared() {
        var confirmCount = 0
        var cancelCount = 0
        var enabled by mutableStateOf(true)

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            ZenTheme {
                HoldToConfirmButton(
                    label = "End Sit",
                    enabled = enabled,
                    onConfirm = { confirmCount++ },
                    onHoldCancel = { cancelCount++ },
                )
            }
        }

        val node = composeTestRule.onNodeWithText("End Sit")
        node.performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(1_000L)
        enabled = false
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(1_500L)
        node.performTouchInput { up() }
        composeTestRule.mainClock.advanceTimeBy(100L)

        assertThat(confirmCount).isEqualTo(0)
        assertThat(cancelCount).isEqualTo(1)
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Hold 1.5 seconds to confirm"))
    }

    @Test
    fun disabledButton_ignoresHoldPast1500ms() {
        var confirmCount = 0

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            ZenTheme {
                HoldToConfirmButton(
                    label = "Locked",
                    enabled = false,
                    onConfirm = { confirmCount++ },
                )
            }
        }

        val node = composeTestRule.onNodeWithText("Locked")
        node.performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(2_000L)
        node.performTouchInput { up() }

        assertThat(confirmCount).isEqualTo(0)
    }

    @Test
    fun talkBackLongClickAction_confirmsAndAnnouncesHoldHint() {
        var confirmCount = 0
        composeTestRule.setContent {
            ZenTheme {
                HoldToConfirmButton(label = "Skip stage", onConfirm = { confirmCount++ })
            }
        }

        val node = composeTestRule.onNodeWithText("Skip stage")
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Hold 1.5 seconds to confirm"))
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        node.performSemanticsAction(SemanticsActions.OnLongClick)

        assertThat(confirmCount).isEqualTo(1)
    }

    @Test
    fun disabledButton_exposesNoLongClickAction() {
        composeTestRule.setContent {
            ZenTheme {
                HoldToConfirmButton(label = "Locked", enabled = false, onConfirm = {})
            }
        }
        composeTestRule.onNodeWithText("Locked").assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
    }
}
