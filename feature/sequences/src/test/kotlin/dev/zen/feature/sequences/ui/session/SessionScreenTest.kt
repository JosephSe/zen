package dev.zen.feature.sequences.ui.session

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.session.SessionPhase
import dev.zen.feature.sequences.testing.SessionFixtures.count
import dev.zen.feature.sequences.testing.SessionFixtures.plan
import dev.zen.feature.sequences.testing.SessionFixtures.timed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class)
class SessionScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    /** Stateful stand-in for the controller: the real timeline on a manual clock. */
    private class Harness(runtime: SessionRuntime) {
        var runtime by mutableStateOf(runtime)
        var now = 0L
        var skips = 0
        var ends = 0
        var countTaps = 0

        fun tap() {
            countTaps++
            now += 1_000L
            runtime = SessionTimeline.recordTap(runtime, now).runtime
        }

        fun togglePause() {
            runtime = if (runtime.isPaused) SessionTimeline.resume(runtime, now) else SessionTimeline.pause(runtime, now)
        }
    }

    private fun show(harness: Harness, veilEnabled: Boolean = true, mutedOutput: AudioOutput? = null) {
        composeTestRule.setContent {
            ZenTheme {
                SessionScreen(
                    model = SessionScreenModel.from(harness.runtime, harness.now),
                    veilEnabled = veilEnabled,
                    dimAfterSeconds = 10,
                    onTogglePause = harness::togglePause,
                    onSkip = { harness.skips++ },
                    onEnd = { harness.ends++ },
                    onCountTap = harness::tap,
                    mutedOutput = mutedOutput,
                )
            }
        }
    }

    @Test
    fun aMutedBellStream_isShownDimlyInTheHeader_andNotOtherwise() {
        show(Harness(SessionTimeline.start(plan(timed(10.minutes)), 0L, 0L).runtime), mutedOutput = AudioOutput.ALARM)
        composeTestRule.onNodeWithTag("session_muted_output").assertIsDisplayed()
        composeTestRule.onNodeWithText("Alarm volume is at zero: bells are silent").assertIsDisplayed()
    }

    @Test
    fun systemBack_neverLeavesARunningSit() {
        val harness = Harness(SessionTimeline.start(plan(timed(5.minutes)), 0L, 0L).runtime)
        var left = 0
        var back: OnBackPressedDispatcher? = null
        composeTestRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            // Stands in for the navigation host, which would otherwise pop to a lit screen.
            BackHandler { left++ }
            ZenTheme {
                SessionScreen(
                    model = SessionScreenModel.from(harness.runtime, harness.now),
                    veilEnabled = true,
                    dimAfterSeconds = 10,
                    onTogglePause = {},
                    onSkip = {},
                    onEnd = { harness.ends++ },
                    onCountTap = {},
                )
            }
        }

        composeTestRule.runOnUiThread { requireNotNull(back).onBackPressed() }
        composeTestRule.waitForIdle()

        assertThat(left).isEqualTo(0)
        assertThat(harness.ends).isEqualTo(0)
    }

    @Test
    fun countStage_tapsAnywhereAdvanceTheMala() {
        val harness = Harness(SessionTimeline.start(plan(count(5), timed(1.minutes)), 0L, 0L).runtime)
        show(harness, veilEnabled = false)

        composeTestRule.onNodeWithTag("session_readout").assertTextEquals("0 / 5")
        composeTestRule.onNodeWithText("Tap anywhere or press Volume Down per breath").assertIsDisplayed()
        repeat(3) { composeTestRule.onNodeWithTag("session_canvas").performClick() }

        composeTestRule.onNodeWithTag("session_readout").assertTextEquals("3 / 5")
        assertThat(harness.countTaps).isEqualTo(3)
    }

    @Test
    fun countStage_lastTapAutoAdvancesToTheNextStage() {
        val harness = Harness(SessionTimeline.start(plan(count(2), timed(1.minutes)), 0L, 0L).runtime)
        show(harness, veilEnabled = false)

        repeat(2) { composeTestRule.onNodeWithTag("session_canvas").performClick() }

        assertThat(SessionScreenModel.from(harness.runtime, harness.now).phase).isEqualTo(SessionPhase.TIMED)
        composeTestRule.onNodeWithTag("session_readout").assertTextEquals("01:00")
        composeTestRule.onNodeWithTag("session_stage_label").assertTextEquals("Stage 2 · 2 of 2")
    }

    @Test
    fun timedStage_canvasTapNeverCounts() {
        val harness = Harness(SessionTimeline.start(plan(timed(1.minutes)), 0L, 0L).runtime)
        show(harness, veilEnabled = false)

        composeTestRule.onNodeWithTag("session_canvas").performClick()

        assertThat(harness.countTaps).isEqualTo(0)
        composeTestRule.onNodeWithTag("session_readout").assertTextEquals("01:00")
    }

    @Test
    fun skip_firesOnlyAfterTheFullHold() {
        val harness = Harness(SessionTimeline.start(plan(timed(1.minutes)), 0L, 0L).runtime)
        composeTestRule.mainClock.autoAdvance = false
        show(harness, veilEnabled = false)
        val skip = composeTestRule.onNodeWithTag("session_skip")

        skip.performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(800L)
        skip.performTouchInput { up() }
        composeTestRule.mainClock.advanceTimeBy(100L)
        assertThat(harness.skips).isEqualTo(0)

        skip.performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(1_600L)
        skip.performTouchInput { up() }
        composeTestRule.mainClock.advanceTimeBy(100L)
        assertThat(harness.skips).isEqualTo(1)
        assertThat(harness.ends).isEqualTo(0)
    }

    @Test
    fun pauseButton_togglesAndShowsPausedCaption() {
        val harness = Harness(SessionTimeline.start(plan(timed(1.minutes)), 0L, 0L).runtime)
        show(harness)

        composeTestRule.onNodeWithTag("session_pause").performClick()

        composeTestRule.onNodeWithText("Resume").assertIsDisplayed()
        composeTestRule.onNodeWithTag("session_caption").assertTextEquals("Paused")
    }

    // TalkBack could still find and press Pause, Skip and End through the black veil.
    @Test
    fun underTheVeil_talkBackReachesOnlyTheVeil_andTheControlsComeBackWithTheLight() {
        show(Harness(SessionTimeline.start(plan(timed(10.minutes)), 0L, 0L).runtime))
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("session_end").assertExists()

        composeTestRule.mainClock.advanceTimeBy(11_500L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertIsDisplayed()
        listOf("session_pause", "session_skip", "session_end", "session_canvas", "session_stage_label").forEach { tag ->
            // The merged tree is what TalkBack reads.
            composeTestRule.onNodeWithTag(tag).assertDoesNotExist()
        }

        // Raw tap in Timed sit does not reveal; TalkBack's named OnClick action reveals controls.
        composeTestRule.onNodeWithTag("zero_photon_veil").performClick()
        composeTestRule.mainClock.advanceTimeBy(400L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertIsDisplayed()

        composeTestRule.onNodeWithTag("zero_photon_veil").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(400L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertDoesNotExist()
        composeTestRule.onNodeWithTag("session_end").assertExists()
    }

    @Test
    fun veil_fallsAfterTheDelayAnd900msHoldLiftsIt_withoutArmingSkipUntilRelease() {
        val harness = Harness(SessionTimeline.start(plan(timed(5.minutes)), 0L, 0L).runtime)
        composeTestRule.mainClock.autoAdvance = false
        show(harness)
        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertDoesNotExist()

        composeTestRule.mainClock.advanceTimeBy(10_500L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertIsDisplayed()

        // 900 ms hold reveals controls, keeping Skip/End disabled until finger lifts.
        composeTestRule.onNodeWithTag("session_root").performTouchInput { down(0, center) }
        composeTestRule.mainClock.advanceTimeBy(1_200L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertDoesNotExist()
        composeTestRule.onNodeWithTag("session_skip").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("session_end").assertIsNotEnabled()

        composeTestRule.onNodeWithTag("session_root").performTouchInput { up(0) }
        composeTestRule.mainClock.advanceTimeBy(100L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("session_skip").assertIsEnabled()
        composeTestRule.onNodeWithTag("session_end").assertIsEnabled()
    }

    @Test
    fun countStage_theVeilWaitsForAHoldInProgress_andCountsDownAfterTheRelease() {
        val harness = Harness(SessionTimeline.start(plan(count(10), timed(1.minutes)), 0L, 0L).runtime)
        composeTestRule.mainClock.autoAdvance = false
        show(harness)
        // The finger takes a moment to find the button, leaving less than a whole hold before the veil.
        composeTestRule.mainClock.advanceTimeBy(1_000L)
        val skip = composeTestRule.onNodeWithTag("session_skip")

        skip.performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(1_300L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertDoesNotExist()
        composeTestRule.mainClock.advanceTimeBy(300L)
        assertThat(harness.skips).isEqualTo(1)
        // Resting on the button keeps the screen lit.
        composeTestRule.mainClock.advanceTimeBy(3_000L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertDoesNotExist()

        skip.performTouchInput { up() }
        // With the clock held, the release is only applied once the main looper has run.
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(1_800L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertDoesNotExist()
        composeTestRule.mainClock.advanceTimeBy(700L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertIsDisplayed()
    }

    @Test
    fun countStage_tapOnTheVeilCountsWithoutLiftingIt() {
        val harness = Harness(SessionTimeline.start(plan(count(10), timed(1.minutes)), 0L, 0L).runtime)
        composeTestRule.mainClock.autoAdvance = false
        show(harness)
        composeTestRule.mainClock.advanceTimeBy(2_500L)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertIsDisplayed()

        composeTestRule.onNodeWithTag("zero_photon_veil").performClick()
        composeTestRule.mainClock.advanceTimeBy(1_000L)

        assertThat(harness.countTaps).isEqualTo(1)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertIsDisplayed()

        // Holding 900 ms on Count veil reveals controls without adding a bead.
        composeTestRule.onNodeWithTag("zero_photon_veil").performTouchInput {
            down(0, center)
            advanceEventTime(950L)
            move()
            up(0)
        }
        composeTestRule.mainClock.advanceTimeBy(400L)
        assertThat(harness.countTaps).isEqualTo(1)
        composeTestRule.onNodeWithTag("zero_photon_veil").assertDoesNotExist()
        composeTestRule.onNodeWithTag("session_return_darkness").assertIsDisplayed()
    }
}
