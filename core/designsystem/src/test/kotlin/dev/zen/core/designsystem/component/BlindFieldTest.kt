package dev.zen.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.zen.core.common.BlindInputAction
import dev.zen.core.common.BlindInputMode
import dev.zen.core.designsystem.theme.ZenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BlindFieldTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun revealHold_disablesDestructiveButtonUntilPointerUp() {
        var revealed by mutableStateOf(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ZenTheme {
                val controller =
                    rememberBlindInputController(mode = BlindInputMode.OTHER_SIT) { action ->
                        if (action == BlindInputAction.REVEAL_CONTROLS) revealed = true
                    }
                val awaitingRelease = controller.state.awaitingReleaseAfterReveal
                Box(Modifier.fillMaxSize().testTag("root").blindInputSurface(controller)) {
                    if (revealed) {
                        Button(
                            onClick = {},
                            enabled = !awaitingRelease,
                            modifier = Modifier.testTag("action"),
                        ) {
                            Text("End")
                        }
                    }
                }
            }
        }

        rule.onNodeWithTag("root").performTouchInput { down(0, center) }
        rule.mainClock.advanceTimeBy(1_000L)
        rule.onNodeWithTag("action").assertIsNotEnabled()

        rule.onNodeWithTag("root").performTouchInput { up(0) }
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        rule.onNodeWithTag("action").assertIsEnabled()
    }
}
