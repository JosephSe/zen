package dev.zen.feature.liminal.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.liminal.data.PowerState
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.SweetSpots
import dev.zen.feature.liminal.testing.NightFixtures.bookmark
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
import dev.zen.feature.liminal.ui.history.NightHistoryScreen
import dev.zen.feature.liminal.ui.history.NightHistoryUiState
import dev.zen.feature.liminal.ui.night.NightScreen
import dev.zen.feature.liminal.ui.night.NightScreenModel
import dev.zen.feature.liminal.ui.setup.NightChoices
import dev.zen.feature.liminal.ui.setup.NightSetupScreen
import dev.zen.feature.liminal.ui.setup.NightSetupUiState
import dev.zen.feature.liminal.ui.summary.NightSummaryScreen
import dev.zen.feature.liminal.ui.summary.NightSummaryUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-rUS")
class NightScreensTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val profile = AcousticProfile(id = 1L, name = "Next to Pillow (Quiet)", whisperFloorDb = -36f, cueBoostDb = 2f)
    private val config = LiminalConfig(profile = profile)
    private val t0 = 1_000_000L

    private fun night(model: NightScreenModel?, events: MutableList<String>) {
        composeTestRule.setContent {
            NightScreen(
                model = model,
                onTap = { events += "tap" },
                onEnd = { events += "end" },
                onOpenSummary = { events += "summary" },
            )
        }
    }

    @Test
    fun conditioning_guidesWithACountdownAndIsNotATapTarget() {
        val events = mutableListOf<String>()
        night(NightScreenModel.from(LiminalTimeline.start(config, t0, 0L), t0 + 19_000L), events)
        composeTestRule.onNodeWithTag("conditioning_countdown").assertTextEquals("02:41")
        composeTestRule.onNodeWithTag("conditioning_pulses").assertTextEquals("Totem 0 of 4")
        composeTestRule.onNodeWithTag("night_tap_area").assertDoesNotExist()
        composeTestRule.onNodeWithTag("conditioning_screen").performClick()
        assertThat(events).isEmpty()
    }

    @Test
    fun night_theWholeBlackScreenBookmarks() {
        val events = mutableListOf<String>()
        val bookmarked = LiminalTimeline.tap(LiminalTimeline.start(config.copy(runBedtimeConditioning = false), t0, 0L), t0 + 1L).runtime
        night(NightScreenModel.from(bookmarked, t0 + 2L), events)
        composeTestRule.onNodeWithTag("night_status").assertTextEquals("Sleep well · tap anywhere to bookmark · 1 bookmark")
        composeTestRule.onNodeWithTag("night_tap_area").performClick()
        composeTestRule.onNodeWithTag("night_end").performClick()
        assertThat(events).containsExactly("tap")
    }

    @Test
    fun finishedNight_staysDarkAndOpensTheSummaryOnlyWhenAsked() {
        val events = mutableListOf<String>()
        val ended = LiminalTimeline.end(LiminalTimeline.start(config, t0, 0L), t0 + 1L)
        night(NightScreenModel.from(ended, t0 + 2L), events)
        composeTestRule.onNodeWithTag("night_complete").assertIsDisplayed()
        composeTestRule.onNodeWithTag("night_tap_area").assertDoesNotExist()
        composeTestRule.onNodeWithTag("night_open_summary").performClick()
        assertThat(events).containsExactly("summary")
    }

    @Test
    fun setup_warnsAboutChargingOnBeddingAndStarts() {
        val events = mutableListOf<String>()
        composeTestRule.setContent {
            ZenTheme {
                NightSetupScreen(
                    state =
                    NightSetupUiState(
                        loading = false,
                        profiles = listOf(profile),
                        choices = NightChoices(profileId = 1L),
                        power = PowerState(isCharging = true, batteryPct = 90),
                    ),
                    onBack = {},
                    onModeSelected = { events += "mode:$it" },
                    onPlacementSelected = { events += "placement:$it" },
                    onProfileSelected = { events += "profile:$it" },
                    onConditioningChanged = { events += "conditioning:$it" },
                    onStart = { events += "start" },
                )
            }
        }
        composeTestRule.onNodeWithTag("setup_mode_tlr").assertIsSelected()
        composeTestRule.onNodeWithTag("setup_charging_warning").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("setup_mode_wbtb").performClick()
        composeTestRule.onNodeWithTag("setup_placement_nightstand").performClick()
        composeTestRule.onNodeWithTag("setup_conditioning").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("setup_start").performScrollTo().performClick()
        assertThat(events).containsExactly("mode:WBTB_CANWILD", "placement:NIGHTSTAND", "conditioning:false", "start").inOrder()
    }

    @Test
    fun setup_cannotStartWithoutAProfile() {
        composeTestRule.setContent {
            ZenTheme {
                NightSetupScreen(NightSetupUiState(loading = false), {}, {}, {}, {}, {}, {})
            }
        }
        composeTestRule.onNodeWithTag("setup_start").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun summary_highlightsTheSweetSpotAndAdoptsItsLevel() {
        val events = mutableListOf<String>()
        val night = record(id = 2L, events = listOf(chime(300, -34f), chime(301, -32.5f, pulse = 1), bookmark(304)))
        composeTestRule.setContent {
            ZenTheme {
                NightSummaryScreen(
                    state =
                    NightSummaryUiState(
                        loading = false,
                        record = night,
                        sweetSpots = SweetSpots.find(night.events),
                        profile = profile,
                    ),
                    onDone = { events += "done" },
                    onAdopt = { events += "adopt:${it.cue.levelDb}" },
                    onTagToggled = { events += "tag:$it" },
                    onNoteChange = { events += "note:$it" },
                )
            }
        }
        composeTestRule.onNodeWithTag("summary_title").assertTextEquals("Night complete")
        composeTestRule.onNodeWithTag("summary_timeline").assertIsDisplayed()
        composeTestRule.onNodeWithTag("summary_sweet_spot_0").performScrollTo()
        composeTestRule.onNodeWithText("2.4 % vol", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("summary_adopt_0").performScrollTo().assertTextContains("−32.5 dB", substring = true).performClick()
        composeTestRule.onNodeWithTag("summary_tag_${NightTag.OBE_EXIT.name}").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("summary_note").performScrollTo().performTextInput("Hum")
        composeTestRule.onNodeWithTag("summary_done").performScrollTo().performClick()
        assertThat(events).containsExactly("adopt:-32.5", "tag:OBE_EXIT", "note:Hum", "done").inOrder()
    }

    @Test
    fun summary_saysSoWhenNoChimePrecededABookmark() {
        val night = record(events = listOf(chime(300), bookmark(330)))
        composeTestRule.setContent {
            ZenTheme {
                NightSummaryScreen(NightSummaryUiState(loading = false, record = night, profile = profile), {}, {}, {}, {})
            }
        }
        composeTestRule.onNodeWithTag("summary_sweet_spot_none").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("summary_adopt_0").assertDoesNotExist()
    }

    @Test
    fun history_listsNightsAndOpensOne() {
        val opened = mutableListOf<Long>()
        composeTestRule.setContent {
            ZenTheme {
                NightHistoryScreen(
                    state = NightHistoryUiState(loading = false, nights = listOf(record(id = 5L, events = listOf(chime(300), bookmark(301))).copy(tags = setOf(NightTag.LUCID_DREAM)))),
                    onBack = {},
                    onOpenNight = { opened += it },
                    zone = ZoneId.of("UTC"),
                )
            }
        }
        composeTestRule.onNodeWithTag("night_history_totals").assertTextEquals("1 night · 1 bookmark")
        composeTestRule.onNodeWithTag("night_history_row_5").assertTextContains("Lucid dream", substring = true).performClick()
        assertThat(opened).containsExactly(5L)
    }
}
