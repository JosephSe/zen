package dev.zen.feature.sequences.ui.rehearse

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.domain.StageSpec
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class)
class CrossingRehearsalTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun idleFirstAttemptTimesOut() {
        showCrossing()
        beginAndWaitForTimeout()
    }

    @Test
    fun repeatAfterFinalBeadStartsAFreshTimeout() {
        showCrossing()
        compose.onNodeWithTag("rehearse_begin").performClick()
        compose.onNodeWithTag("rehearse_next").performClick()
        compose.onNodeWithTag("rehearse_explanation").assertTextContains("finished", substring = true)
        compose.onNodeWithTag("rehearse_repeat").performClick()
        beginAndWaitForTimeout()
    }

    private fun showCrossing() {
        compose.setContent {
            ZenTheme {
                CrossingRehearsal(
                    from = StageSpec.Count(8),
                    to = StageSpec.Timed(4.minutes),
                    bellId = "bowl_soft",
                    activePractice = false,
                    onDone = {},
                    onListen = {},
                    onStopListen = {},
                )
            }
        }
    }

    private fun beginAndWaitForTimeout() {
        compose.onNodeWithTag("rehearse_begin").performClick()
        compose.onNodeWithTag("rehearse_next").assertIsDisplayed()
        // The rehearsal reads Android uptime while its polling delay runs on the Compose clock.
        compose.mainClock.advanceTimeBy(500)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(21))
        compose.mainClock.advanceTimeBy(21_000)
        compose.onNodeWithTag("rehearse_explanation").assertTextContains("Twenty seconds", substring = true)
        compose.onNodeWithTag("rehearse_dark").assertDoesNotExist()
    }
}
