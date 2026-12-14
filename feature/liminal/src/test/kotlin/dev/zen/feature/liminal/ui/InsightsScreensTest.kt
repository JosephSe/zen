package dev.zen.feature.liminal.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.domain.GateAdvice
import dev.zen.feature.liminal.domain.OutcomeRates
import dev.zen.feature.liminal.domain.PracticeInsights
import dev.zen.feature.liminal.domain.RemHitRate
import dev.zen.feature.liminal.domain.SleepStage
import dev.zen.feature.liminal.domain.SleepStageInterval
import dev.zen.feature.liminal.domain.SweetSpots
import dev.zen.feature.liminal.testing.NightFixtures.MIN
import dev.zen.feature.liminal.testing.NightFixtures.WALL0
import dev.zen.feature.liminal.testing.NightFixtures.bookmark
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
import dev.zen.feature.liminal.ui.components.HypnogramChart
import dev.zen.feature.liminal.ui.insights.InsightsScreen
import dev.zen.feature.liminal.ui.insights.InsightsUiState
import dev.zen.feature.liminal.ui.insights.RemOverview
import dev.zen.feature.liminal.ui.summary.NightSummaryScreen
import dev.zen.feature.liminal.ui.summary.NightSummaryUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-rUS")
class InsightsScreensTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val practice =
        PracticeInsights(
            withSadhana = OutcomeRates(nights = 4, breakthrough = 3, obeExit = 2, vibrations = 2, lucid = 1, bookmarkedNights = 3, bookmarks = 5),
            withoutSadhana = OutcomeRates(nights = 4, breakthrough = 1, vibrations = 1, bookmarkedNights = 1, bookmarks = 1),
            obeMedianSitMinutes = 40,
            obeMedianBreaths = 108,
            sweetSpots = 3,
            sweetSpotOffsetMs = 320 * MIN,
            sweetSpotLevelDb = -31f,
        )

    private fun insights(state: InsightsUiState, events: MutableList<String> = mutableListOf()) {
        composeTestRule.setContent {
            ZenTheme {
                InsightsScreen(
                    state = state,
                    onBack = { events += "back" },
                    onSyncWearable = { events += "sync" },
                    onOpenHealthConnect = { events += "settings" },
                    onTuneGate = { events += "tune" },
                    onResetGate = { events += "reset" },
                )
            }
        }
    }

    @Test
    fun insights_comparePractice_andShowTheSweetSpot() {
        insights(InsightsUiState(loading = false, practice = practice, nights = 8))
        composeTestRule.onNodeWithTag("insights_practice").assertIsDisplayed()
        composeTestRule.onNodeWithTag("insights_obe_median").assertTextContains("40 min and counted 108 breaths", substring = true)
        composeTestRule.onNodeWithTag("insights_sweet_spot").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("+5 h 20 m after lights-out, at −31 dB", substring = true).assertIsDisplayed()
    }

    @Test
    fun insights_beforeOptingIn_offerTheSync_andAfterARefusalHealthConnect() {
        val events = mutableListOf<String>()
        insights(InsightsUiState(loading = false, practice = practice, nights = 8, health = HealthAccess.NOT_GRANTED, healthDenied = true), events)
        composeTestRule.onNodeWithTag("insights_health_sync").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("insights_health_settings").performScrollTo().performClick()
        assertThat(events).containsExactly("sync", "settings").inOrder()
    }

    @Test
    fun insights_withAdvice_tuneTheGateInOneTap() {
        val events = mutableListOf<String>()
        val rem = RemOverview(syncedNights = 6, hitRate = RemHitRate(4, 6), advice = GateAdvice(nights = 6, medianOnsetMs = 290 * MIN, silenceGateMs = 295 * MIN))
        insights(InsightsUiState(loading = false, practice = practice, nights = 8, health = HealthAccess.GRANTED, rem = rem), events)
        composeTestRule.onNodeWithTag("insights_rem_hit_rate").performScrollTo().assertTextContains("67% (4 of 6 chimes in REM)", substring = true)
        composeTestRule.onNodeWithTag("insights_rem_onset").assertTextContains("+4 h 50 m", substring = true)
        composeTestRule.onNodeWithTag("insights_tune_gate").performScrollTo().assertTextContains("4 h 55 m", substring = true).performClick()
        composeTestRule.onNodeWithTag("insights_gate_current").assertTextContains("4 h 45 m (default)", substring = true)
        assertThat(events).containsExactly("tune")
    }

    @Test
    fun insights_onceTuned_theButtonRestsAndResetIsOffered() {
        val events = mutableListOf<String>()
        val rem = RemOverview(6, RemHitRate(4, 6), GateAdvice(6, 290 * MIN, 295 * MIN))
        insights(InsightsUiState(loading = false, nights = 8, health = HealthAccess.GRANTED, rem = rem, tunedGateMinutes = 295), events)
        composeTestRule.onNodeWithTag("insights_tune_gate").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("insights_gate_current").assertTextContains("4 h 55 m (tuned)", substring = true)
        composeTestRule.onNodeWithTag("insights_reset_gate").performClick()
        assertThat(events).containsExactly("reset")
    }

    @Test
    fun summary_wearable_offersTheSyncThenShowsTheHitRate() {
        val events = mutableListOf<String>()
        val night = record(events = listOf(chime(300), chime(330)))
        var state by mutableStateOf(NightSummaryUiState(loading = false, record = night, health = HealthAccess.NOT_GRANTED, evidenceRequested = true))
        composeTestRule.setContent {
            ZenTheme {
                NightSummaryScreen(
                    state = state,
                    onDone = {},
                    onAdopt = {},
                    onTagToggled = {},
                    onNoteChange = {},
                    onSyncWearable = { events += "sync" },
                )
            }
        }
        composeTestRule.onNodeWithTag("summary_health_sync").performScrollTo().performClick()
        assertThat(events).containsExactly("sync")

        // Allowed: the stages arrive; only the chime inside recorded sleep counts.
        state =
            state.copy(
                health = HealthAccess.GRANTED,
                sleepStages = listOf(SleepStageInterval(WALL0 + 290 * MIN, WALL0 + 310 * MIN, SleepStage.REM)),
            )
        composeTestRule.onNodeWithTag("summary_rem_hit_rate").performScrollTo().assertTextContains("100% (1 of 1 chimes in REM)", substring = true)
        composeTestRule.onNodeWithTag("summary_health_sync").assertDoesNotExist()
    }

    @Test
    fun hypnogramChart_labelsNeighborChimesAsChimeWhenStagesAreEmpty() {
        val night = record(events = listOf(chime(260), chime(300), bookmark(304), chime(340)))
        composeTestRule.setContent {
            ZenTheme {
                HypnogramChart(
                    record = night,
                    spots = SweetSpots.find(night.events),
                    stages = emptyList(),
                )
            }
        }
        composeTestRule.onNodeWithText("SWEET SPOT", substring = true).assertIsDisplayed()
        composeTestRule.onAllNodesWithText("CHIME", substring = true).assertCountEquals(2)
        composeTestRule.onNodeWithText("REM", substring = true).assertDoesNotExist()
    }
}
