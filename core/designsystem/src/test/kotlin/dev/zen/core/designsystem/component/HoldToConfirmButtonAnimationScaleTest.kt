package dev.zen.core.designsystem.component

import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression: the hold must last 1.5 s of real time whatever the system animation speed. On a phone
 * set to 0.5× animations a 0.8 s hold used to end the sit, and with *Remove animations* (0×) a
 * single touch did.
 */
@RunWith(AndroidJUnit4::class)
class HoldToConfirmButtonHalfSpeedTest {
    @get:Rule
    val composeTestRule = createComposeRule(effectContext = scale(0.5f))

    @Test
    fun aHalfSpeedAnimationSetting_doesNotShortenTheHold() = composeTestRule.assertHoldTakesFull1500ms()
}

@RunWith(AndroidJUnit4::class)
class HoldToConfirmButtonNoAnimationTest {
    @get:Rule
    val composeTestRule = createComposeRule(effectContext = scale(0f))

    @Test
    fun removedAnimations_doNotConfirmOnTouch() = composeTestRule.assertHoldTakesFull1500ms()
}

private fun scale(factor: Float) = object : MotionDurationScale {
    override val scaleFactor: Float = factor
}

private fun ComposeContentTestRule.assertHoldTakesFull1500ms() {
    var confirmCount = 0
    var cancelCount = 0
    mainClock.autoAdvance = false
    setContent {
        ZenTheme {
            HoldToConfirmButton(label = "End Sit", onConfirm = { confirmCount++ }, onHoldCancel = { cancelCount++ })
        }
    }
    val node = onNodeWithText("End Sit")

    node.performTouchInput { down(center) }
    mainClock.advanceTimeBy(800L)
    node.performTouchInput { up() }
    mainClock.advanceTimeBy(1_000L)
    assertThat(confirmCount).isEqualTo(0)
    assertThat(cancelCount).isEqualTo(1)

    node.performTouchInput { down(center) }
    mainClock.advanceTimeBy(1_400L)
    assertThat(confirmCount).isEqualTo(0)
    mainClock.advanceTimeBy(150L)
    assertThat(confirmCount).isEqualTo(1)
    node.performTouchInput { up() }
    mainClock.advanceTimeBy(100L)
    assertThat(cancelCount).isEqualTo(1)
}
