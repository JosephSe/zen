package dev.zen.feature.liminal.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.StreamStep
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.database.entity.NightAnchorObservation
import dev.zen.core.designsystem.component.GlyphRehearsal
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.testing.FakeClock
import dev.zen.feature.liminal.data.PowerState
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.RecallStatus
import dev.zen.feature.liminal.domain.ReturnAction
import dev.zen.feature.liminal.domain.SweetSpots
import dev.zen.feature.liminal.domain.WristCueMode
import dev.zen.feature.liminal.testing.FakeAcousticProfileRepository
import dev.zen.feature.liminal.testing.FakeLiminalController
import dev.zen.feature.liminal.testing.FakeNightHistoryRepository
import dev.zen.feature.liminal.testing.FakeSleepStageSource
import dev.zen.feature.liminal.testing.FakeVoiceMemoPlayer
import dev.zen.feature.liminal.testing.NightFixtures.bookmark
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
import dev.zen.feature.liminal.ui.history.NightHistoryRouteScreen
import dev.zen.feature.liminal.ui.history.NightHistoryScreen
import dev.zen.feature.liminal.ui.history.NightHistoryUiState
import dev.zen.feature.liminal.ui.history.NightHistoryViewModel
import dev.zen.feature.liminal.ui.night.NightScreen
import dev.zen.feature.liminal.ui.night.NightScreenModel
import dev.zen.feature.liminal.ui.setup.NightChoices
import dev.zen.feature.liminal.ui.setup.NightSetupScreen
import dev.zen.feature.liminal.ui.setup.NightSetupUiState
import dev.zen.feature.liminal.ui.summary.MemoPlayback
import dev.zen.feature.liminal.ui.summary.NightSummaryRouteScreen
import dev.zen.feature.liminal.ui.summary.NightSummaryScreen
import dev.zen.feature.liminal.ui.summary.NightSummaryUiState
import dev.zen.feature.liminal.ui.summary.NightSummaryViewModel
import dev.zen.feature.liminal.ui.summary.VoiceMemoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun returnWitness_exclusivelyOwnsReleaseAndOffersAnAccessibleAlternative() {
        val actions = mutableListOf<String>()
        val model = voiceNight().copy(returnOptions = true, witness = true, phase = dev.zen.feature.liminal.domain.NightPhase.WBTB_BRIDGE)
        composeTestRule.setContent {
            NightScreen(model, { actions += "tap" }, {}, {}, onMemoStart = { actions += "memo" }, onReturn = { actions += it.name })
        }
        composeTestRule.onNodeWithTag("night_tap_area").performCustomAccessibilityActionWithLabel("Record return time")
        composeTestRule.onNodeWithTag("night_tap_area").performCustomAccessibilityActionWithLabel("Show controls")
        composeTestRule.onNodeWithText("Rest a finger").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("night_tap_area").assertDoesNotExist()
        composeTestRule.onNodeWithTag("return_contact").performTouchInput {
            down(center)
            advanceEventTime(2100)
            up()
        }
        composeTestRule.onNodeWithTag("night_tap_area").assertIsDisplayed()
        assertThat(actions).containsExactly(ReturnAction.RECORD.name, ReturnAction.RECORD.name)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun glyphCapture_swipeAccessibleActionAndGridEachSaveOnce() {
        val actions = mutableListOf<String>()
        val model = voiceNight().copy(glyphs = true)
        composeTestRule.setContent {
            NightScreen(model, { actions += "tap" }, { actions += "end" }, {}, onGlyph = { actions += it.name })
        }
        val area = composeTestRule.onNodeWithTag("night_tap_area")
        area.performTouchInput {
            down(center)
            moveTo(center + Offset(0f, -40.dp.toPx()), 150)
            up()
        }
        area.performCustomAccessibilityActionWithLabel("Mark Vibrations")
        area.performCustomAccessibilityActionWithLabel("Show controls")
        composeTestRule.onNodeWithText("False awakening").performScrollTo().performClick()
        area.assertIsDisplayed()
        assertThat(actions).containsExactly("LUCID_DREAM", "VIBRATIONS", "FALSE_AWAKENING").inOrder()
    }

    @Test
    fun glyphRehearsal_previewsEachPatternAndWaitsForOptIn() {
        val previews = mutableListOf<PhenomenonTag>()
        var enabled = false
        composeTestRule.setContent {
            GlyphRehearsal(false, { enabled = it }, { previews += it })
        }
        composeTestRule.onNodeWithText("Rehearse gestures · 30 s").performClick()
        composeTestRule.onNodeWithText("Enable gestures").assertDoesNotExist()
        composeTestRule.mainClock.advanceTimeBy(31_000)
        composeTestRule.waitForIdle()
        assertThat(previews).containsExactlyElementsIn(PhenomenonTag.entries).inOrder()
        assertThat(enabled).isFalse()
        composeTestRule.onNodeWithText("Enable gestures").performClick()
        assertThat(enabled).isTrue()
    }

    private fun night(model: NightScreenModel?, events: MutableList<String>) {
        composeTestRule.setContent {
            NightScreen(
                model = model,
                onTap = { events += "tap" },
                onEnd = { events += "end" },
                onOpenSummary = { events += "summary" },
                onMemoStart = { events += "memo_start" },
                onMemoStop = { events += "memo_stop" },
            )
        }
    }

    private fun voiceNight(recording: Boolean = false): NightScreenModel {
        val runtime = LiminalTimeline.start(config.copy(runBedtimeConditioning = false, voiceRecall = true), t0, 0L)
        return NightScreenModel.from(runtime, t0 + 1L, recordingMemo = recording)
    }

    /** Two fingers down, held [holdMs], then both lifted. */
    private fun twoFingerHold(holdMs: Long) {
        composeTestRule.onNodeWithTag("night_tap_area").performTouchInput {
            down(0, center)
            down(1, center + Offset(80f, 0f))
            advanceEventTime(holdMs)
            move()
            up(1)
            up(0)
        }
    }

    @Test
    fun twoFingerHold_recordsAMemo_insteadOfTapping() {
        val events = mutableListOf<String>()
        night(voiceNight(), events)

        twoFingerHold(holdMs = 600L)

        assertThat(events).containsExactly("memo_start", "memo_stop").inOrder()
    }

    /** Presses system Back over [model]; returns how often it got past the night screen. */
    private fun backPresses(model: () -> NightScreenModel?): () -> Int {
        var left = 0
        var back: OnBackPressedDispatcher? = null
        composeTestRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            // Stands in for the navigation host, which would otherwise pop to a lit screen.
            BackHandler { left++ }
            NightScreen(model = model(), onTap = {}, onEnd = {}, onOpenSummary = {})
        }
        return {
            composeTestRule.runOnUiThread { requireNotNull(back).onBackPressed() }
            composeTestRule.waitForIdle()
            left
        }
    }

    @Test
    fun systemBack_neverLeavesARunningNight_evenWhileConditioning() {
        var model by mutableStateOf(NightScreenModel.from(LiminalTimeline.start(config, t0, 0L), t0 + 1L))
        val pressBack = backPresses { model }

        assertThat(pressBack()).isEqualTo(0)

        model = voiceNight()
        assertThat(pressBack()).isEqualTo(0)
    }

    @Test
    fun systemBack_leavesAFinishedNight() {
        val night = LiminalTimeline.start(config.copy(runBedtimeConditioning = false), t0, 0L)
        val finished = NightScreenModel.from(LiminalTimeline.end(night, t0 + 1L), t0 + 2L)
        val pressBack = backPresses { finished }

        assertThat(pressBack()).isEqualTo(1)
    }

    @Test
    fun aTalkBackMemo_stopsWhenTheNightScreenGoesAway() {
        val events = mutableListOf<String>()
        var shown by mutableStateOf(true)
        composeTestRule.setContent {
            if (shown) {
                NightScreen(
                    model = voiceNight(recording = true),
                    onTap = {},
                    onEnd = {},
                    onOpenSummary = {},
                    onMemoStop = { events += "memo_stop" },
                )
            }
        }
        composeTestRule.waitForIdle()
        assertThat(events).isEmpty()

        shown = false
        composeTestRule.waitForIdle()

        assertThat(events).containsExactly("memo_stop")
    }

    @Test
    fun aMemo_stopsWhenTheAppIsLeft() {
        val events = mutableListOf<String>()
        val owner =
            object : LifecycleOwner {
                override val lifecycle = LifecycleRegistry(this)
            }
        composeTestRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                NightScreen(
                    model = voiceNight(recording = true),
                    onTap = {},
                    onEnd = {},
                    onOpenSummary = {},
                    onMemoStop = { events += "memo_stop" },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        composeTestRule.waitForIdle()

        assertThat(events).containsExactly("memo_stop")
    }

    @Test
    fun aShortTwoFingerTouch_doesNothing_andOneFingerStillBookmarks() {
        val events = mutableListOf<String>()
        night(voiceNight(), events)

        twoFingerHold(holdMs = 150L)
        composeTestRule.onNodeWithTag("night_tap_area").performClick()

        assertThat(events).containsExactly("tap")
    }

    @Test
    fun withoutVoiceRecall_aTwoFingerHoldNeverRecords() {
        val events = mutableListOf<String>()
        night(NightScreenModel.from(LiminalTimeline.start(config.copy(runBedtimeConditioning = false), t0, 0L), t0 + 1L), events)

        twoFingerHold(holdMs = 600L)

        assertThat(events).isEmpty()
        composeTestRule.onNodeWithTag("night_tap_area").assert(
            SemanticsMatcher("no voice memo custom action") { node ->
                val actions = node.config.getOrElse(SemanticsActions.CustomActions) { emptyList() }
                actions.none { it.label.contains("voice memo", ignoreCase = true) }
            },
        )
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun recording_saysSo_andOffersAStopActionForTalkBack() {
        val events = mutableListOf<String>()
        night(voiceNight(recording = true), events)

        composeTestRule.onNodeWithTag("night_status").assertDoesNotExist()
        composeTestRule
            .onNodeWithTag("night_tap_area")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Listening · lift your fingers to finish"))
        composeTestRule.onNodeWithTag("night_tap_area").performCustomAccessibilityActionWithLabel("Stop the voice memo")

        assertThat(events).containsExactly("memo_stop")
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
    fun night_theWholeBlackScreenBookmarks_andHidesEndUntilRevealed() {
        val events = mutableListOf<String>()
        val bookmarked = LiminalTimeline.tap(LiminalTimeline.start(config.copy(runBedtimeConditioning = false), t0, 0L), t0 + 1L).runtime
        night(NightScreenModel.from(bookmarked, t0 + 2L), events)
        composeTestRule.onNodeWithTag("night_status").assertTextEquals("Sleep well · tap anywhere to bookmark")
        composeTestRule.onNodeWithTag("night_bookmark_total").assertTextEquals("1 bookmark")
        composeTestRule.onNodeWithTag("night_end").assertDoesNotExist()
        composeTestRule.onNodeWithTag("night_tap_area").performClick()
        assertThat(events).containsExactly("tap")
    }

    @Test
    fun night_statusDisappearsAfter4Seconds_and900msHoldRevealsReleaseGatedEnd() {
        val events = mutableListOf<String>()
        composeTestRule.mainClock.autoAdvance = false
        night(voiceNight(), events)

        composeTestRule.onNodeWithTag("night_status").assertIsDisplayed()
        composeTestRule.mainClock.advanceTimeBy(4_100L)
        composeTestRule.onNodeWithTag("night_status").assertDoesNotExist()
        composeTestRule.onNodeWithTag("night_end").assertDoesNotExist()

        // 900 ms hold reveals controls without bookmarking, and End stays disabled until release.
        composeTestRule.onNodeWithTag("night_screen").performTouchInput {
            down(0, center)
            advanceEventTime(950L)
            move()
        }
        composeTestRule.waitForIdle()
        assertThat(events).isEmpty()
        composeTestRule.onNodeWithTag("night_end").assertIsDisplayed().assertIsNotEnabled()

        composeTestRule.onNodeWithTag("night_screen").performTouchInput { up(0) }
        composeTestRule.mainClock.advanceTimeBy(100L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("night_end").assertIsDisplayed().assertIsEnabled()
        composeTestRule.onNodeWithTag("night_return_darkness").performClick()
        composeTestRule.mainClock.advanceTimeBy(100L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("night_end").assertDoesNotExist()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun night_talkBackShowControls_revealsEndAndHidesOnReturn() {
        val events = mutableListOf<String>()
        night(voiceNight(), events)

        composeTestRule.onNodeWithTag("night_tap_area").performCustomAccessibilityActionWithLabel("Show controls")
        composeTestRule.onNodeWithTag("night_end").assertIsDisplayed()
        composeTestRule.onNodeWithTag("night_return_darkness").performClick()
        composeTestRule.onNodeWithTag("night_end").assertDoesNotExist()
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
        composeTestRule.onNodeWithTag("setup_mode_wbtb").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("setup_placement_nightstand").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("setup_conditioning").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("setup_start").performScrollTo().performClick()
        assertThat(events).containsExactly("mode:WBTB_CANWILD", "placement:NIGHTSTAND", "conditioning:false", "start").inOrder()
    }

    @Test
    fun setup_warnsWhenTheProfilesStreamIsOff_orNotAtItsCalibratedStep() {
        val profile = AcousticProfile(id = 1L, name = "Pillow", calibratedStreamStep = 3)
        var state by mutableStateOf(NightSetupUiState(loading = false, profiles = listOf(profile), streamStep = StreamStep(0, 7)))
        composeTestRule.setContent {
            ZenTheme {
                NightSetupScreen(state, {}, {}, {}, {}, {}, {})
            }
        }
        composeTestRule.onNodeWithTag("setup_stream_muted").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("setup_stream_changed").assertDoesNotExist()

        state = state.copy(streamStep = StreamStep(5, 7))
        composeTestRule.onNodeWithTag("setup_stream_changed").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("setup_stream_muted").assertDoesNotExist()

        state = state.copy(streamStep = StreamStep(3, 7))
        composeTestRule.onNodeWithTag("setup_stream_changed").assertDoesNotExist()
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
    fun setup_watchGateDoesNotEnableUnsupportedWristDelivery() {
        val events = mutableListOf<String>()
        composeTestRule.setContent {
            ZenTheme {
                NightSetupScreen(
                    state =
                    NightSetupUiState(
                        loading = false,
                        profiles = listOf(profile),
                        choices = NightChoices(profileId = 1L, wristCue = WristCueMode.WITH_CHIME),
                        watchReachable = false,
                    ),
                    onBack = {},
                    onModeSelected = {},
                    onPlacementSelected = {},
                    onProfileSelected = {},
                    onConditioningChanged = {},
                    onStart = {},
                    onWristGateChanged = { events += "gate:$it" },
                )
            }
        }
        composeTestRule.onNodeWithTag("setup_watch_status").performScrollTo().assertTextContains("falls back to the phone", substring = true)
        composeTestRule.onNodeWithTag("setup_wrist_cue_with_chime").assertDoesNotExist()
        composeTestRule.onNodeWithTag("setup_watch_tip").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("setup_wrist_gate").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("setup_wrist_cue_wrist_only").assertDoesNotExist()
        assertThat(events).containsExactly("gate:true")
    }

    @Test
    fun setup_legacyWristChoiceStillOffersCaptureOnly() {
        var choices by mutableStateOf(NightChoices(profileId = 1L, wristGate = true))
        composeTestRule.setContent {
            ZenTheme {
                NightSetupScreen(NightSetupUiState(loading = false, choices = choices), {}, {}, {}, {}, {}, {})
            }
        }
        composeTestRule.onNodeWithTag("setup_wrist_alarm_note").assertDoesNotExist()

        choices = choices.copy(wristCue = WristCueMode.WRIST_ONLY)

        composeTestRule.onNodeWithTag("contract_capture").performScrollTo().assertIsDisplayed()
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
                        evidenceRequested = true,
                    ),
                    onDone = { events += "done" },
                    onAdopt = { events += "adopt:${it.cue.levelDb}" },
                    onTagToggled = { events += "tag:$it" },
                    onNoteChange = { events += "note:$it" },
                )
            }
        }
        composeTestRule.onNodeWithTag("summary_title").assertTextEquals("Night complete")
        composeTestRule.onNodeWithTag("summary_timeline").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mark_context_0").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("mark_history_0").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("summary_sweet_spot_0").performScrollTo()
        composeTestRule.onNodeWithText("2.4 % vol", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("summary_adopt_0").performScrollTo().assertTextContains("−32.5 dB", substring = true).performClick()
        composeTestRule.onNodeWithTag("summary_tag_${NightTag.OBE_EXIT.name}").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("summary_note").performScrollTo().performTextInput("Hum")
        composeTestRule.onNodeWithTag("summary_done").performScrollTo().performClick()
        assertThat(events).containsExactly("adopt:-32.5", "tag:OBE_EXIT", "note:Hum", "done").inOrder()
    }

    @Test
    fun summary_aSweetSpotAboveTheBoostLimit_offersAndConfirmsTheCappedLevel() {
        val night = record(id = 2L, events = listOf(chime(300, -20f), bookmark(304)))
        var state by mutableStateOf(NightSummaryUiState(loading = false, record = night, sweetSpots = SweetSpots.find(night.events), profile = profile, evidenceRequested = true))
        composeTestRule.setContent {
            ZenTheme {
                NightSummaryScreen(state = state, onDone = {}, onAdopt = {}, onTagToggled = {}, onNoteChange = {})
            }
        }
        // The floor is −36 dB and a boost stops at +6 dB, so −20 dB cannot be the default.
        composeTestRule.onNodeWithTag("summary_adopt_0").performScrollTo().assertTextContains("−30 dB", substring = true)
        composeTestRule.onNodeWithTag("summary_adopt_0").assertTextContains("−20 dB", substring = true)

        state = state.copy(adoptedCues = setOf(night.events.first().atWall))
        composeTestRule.onNodeWithTag("summary_adopted_0").performScrollTo().assertTextContains("−30 dB", substring = true)
    }

    @Test
    fun summary_saysSoWhenNoChimePrecededABookmark() {
        val night = record(events = listOf(chime(300), bookmark(330)))
        composeTestRule.setContent {
            ZenTheme {
                NightSummaryScreen(NightSummaryUiState(loading = false, record = night, profile = profile, evidenceRequested = true), {}, {}, {}, {})
            }
        }
        composeTestRule.onNodeWithTag("summary_sweet_spot_none").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("summary_adopt_0").assertDoesNotExist()
    }

    @Test
    fun summary_voiceMemos_playScrubAndDelete() {
        val events = mutableListOf<String>()
        val memo = bookmark(304).copy(audioMemo = "night_1_2.m4a", rowId = 71L)
        val night = record(events = listOf(chime(300), memo))
        composeTestRule.setContent {
            ZenTheme {
                NightSummaryScreen(
                    state =
                    NightSummaryUiState(
                        loading = false,
                        record = night,
                        profile = profile,
                        evidenceRequested = true,
                        memos = listOf(VoiceMemoItem("night_1_2.m4a", memo.atWall, 42_000L, memo.rowId)),
                        playback = MemoPlayback("night_1_2.m4a", 5_000L, playing = true),
                    ),
                    onDone = {},
                    onAdopt = {},
                    onTagToggled = {},
                    onNoteChange = {},
                    onToggleMemo = { events += "toggle:$it" },
                    onSeekMemo = { name, _ -> events += "seek:$name" },
                    onDeleteMemo = { events += "delete:$it" },
                )
            }
        }
        val tag = memo.rowId
        composeTestRule.onNodeWithTag("summary_memo_$tag").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("00:05 / 00:42", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("summary_memo_play_$tag").performClick()
        composeTestRule.onNodeWithTag("summary_memo_scrub_$tag").performTouchInput { click(center) }
        // Swiping, even across the scrubber, never deletes a recording.
        composeTestRule.onNodeWithTag("summary_memo_$tag").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        assertThat(events.filter { it.startsWith("delete") }).isEmpty()
        composeTestRule.onNodeWithTag("summary_memo_delete_$tag").performClick()

        assertThat(events.distinct()).containsExactly("toggle:night_1_2.m4a", "seek:night_1_2.m4a", "delete:71").inOrder()
    }

    @Test
    fun summary_leavingTheApp_pausesTheMemo() {
        val memo = bookmark(304).copy(audioMemo = "night_1_2.m4a", rowId = 71L)
        val player = FakeVoiceMemoPlayer(mapOf("night_1_2.m4a" to 42_000L))
        val viewModel =
            NightSummaryViewModel(
                savedStateHandle = SavedStateHandle(mapOf(NightSummaryViewModel.ARG_SESSION_ID to 3L)),
                controller = FakeLiminalController(FakeClock()),
                history = FakeNightHistoryRepository(listOf(record(id = 3L, events = listOf(memo), recallStatus = RecallStatus.COMPLETE))),
                profiles = FakeAcousticProfileRepository(listOf(profile)),
                appScope = CoroutineScope(Dispatchers.Unconfined),
                player = player,
                io = Dispatchers.Unconfined,
                sleep = FakeSleepStageSource(),
            )
        val owner =
            object : LifecycleOwner {
                override val lifecycle = LifecycleRegistry(this)
            }
        composeTestRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                ZenTheme {
                    NightSummaryRouteScreen(viewModel = viewModel, onDone = {})
                }
            }
        }
        composeTestRule.onNodeWithTag("summary_memo_play_${memo.rowId}").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertThat(player.playing).isTrue()

        composeTestRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        composeTestRule.waitForIdle()

        assertThat(player.playing).isFalse()
    }

    @Test
    fun summary_deletingAMemoThenUndo_keepsTheRecording() {
        val memo = bookmark(304).copy(audioMemo = "night_1_2.m4a", rowId = 71L)
        val history = FakeNightHistoryRepository(listOf(record(id = 3L, events = listOf(memo), recallStatus = RecallStatus.COMPLETE)))
        val viewModel =
            NightSummaryViewModel(
                savedStateHandle = SavedStateHandle(mapOf(NightSummaryViewModel.ARG_SESSION_ID to 3L)),
                controller = FakeLiminalController(FakeClock()),
                history = history,
                profiles = FakeAcousticProfileRepository(listOf(profile)),
                appScope = CoroutineScope(Dispatchers.Unconfined),
                player = FakeVoiceMemoPlayer(mapOf("night_1_2.m4a" to 42_000L)),
                io = Dispatchers.Unconfined,
                sleep = FakeSleepStageSource(),
            )
        composeTestRule.setContent {
            ZenTheme {
                NightSummaryRouteScreen(viewModel = viewModel, onDone = {})
            }
        }
        val row = "summary_memo_${memo.rowId}"

        composeTestRule.onNodeWithTag("summary_memo_delete_${memo.rowId}").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(row).assertDoesNotExist()
        composeTestRule.onNodeWithText("Undo").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(row).performScrollTo().assertIsDisplayed()
        assertThat(history.deletedMemos).isEmpty()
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

    @Test
    fun history_swipingANightLeftDeletesIt_andAPendingDeleteOffersUndo() {
        val deleted = mutableListOf<Long>()
        val undone = mutableListOf<Long>()
        composeTestRule.setContent {
            ZenTheme {
                NightHistoryScreen(
                    state = NightHistoryUiState(loading = false, nights = listOf(record(id = 5L)), pendingDelete = record(id = 6L)),
                    onBack = {},
                    onOpenNight = {},
                    onDelete = { deleted += it },
                    onUndoDelete = { undone += it },
                )
            }
        }

        composeTestRule.onNodeWithTag("night_history_row_5").performTouchInput { swipeLeft() }
        composeTestRule.onNodeWithText("Undo").performClick()
        composeTestRule.waitForIdle()

        assertThat(deleted).containsExactly(5L)
        assertThat(undone).containsExactly(6L)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun history_talkBackFindsDeleteOnTheFocusedNightRow() {
        val deleted = mutableListOf<Long>()
        composeTestRule.setContent {
            ZenTheme {
                NightHistoryScreen(
                    state = NightHistoryUiState(loading = false, nights = listOf(record(id = 5L))),
                    onBack = {},
                    onOpenNight = {},
                    onDelete = { deleted += it },
                )
            }
        }

        val row = composeTestRule.onNodeWithTag("night_history_row_5")
        row.assertTextContains("Night complete", substring = true)
        row.performCustomAccessibilityActionWithLabel("Delete")

        assertThat(deleted).containsExactly(5L)
    }

    private fun historyRoute(repo: FakeNightHistoryRepository, opened: MutableList<Long>) {
        val viewModel = NightHistoryViewModel(repo, CoroutineScope(Dispatchers.Unconfined))
        composeTestRule.setContent {
            ZenTheme {
                NightHistoryRouteScreen(viewModel = viewModel, onBack = {}, onOpenNight = { opened += it })
            }
        }
    }

    @Test
    fun history_swipeThenUndo_theNightComesBackAndStays() {
        val repo = FakeNightHistoryRepository(listOf(record(id = 5L), record(id = 4L)))
        historyRoute(repo, mutableListOf())

        composeTestRule.onNodeWithTag("night_history_row_5").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("night_history_row_5").assertDoesNotExist()
        composeTestRule.onNodeWithText("Undo").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("night_history_row_5").assertIsDisplayed()
        assertThat(repo.deletedNights).isEmpty()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun history_openingAnotherNight_commitsThePendingDeleteFirst() {
        val repo = FakeNightHistoryRepository(listOf(record(id = 5L), record(id = 4L)))
        val opened = mutableListOf<Long>()
        historyRoute(repo, opened)
        composeTestRule.onNodeWithTag("night_history_row_5").performCustomAccessibilityActionWithLabel("Delete")
        composeTestRule.waitForIdle()
        assertThat(repo.deletedNights).isEmpty()

        composeTestRule.onNodeWithTag("night_history_row_4").performClick()
        composeTestRule.waitForIdle()

        assertThat(opened).containsExactly(4L)
        assertThat(repo.deletedNights).containsExactly(5L)
        composeTestRule.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    fun setup_defaultsToOneBoundedPulse_andTotemsExposeRadioSemantics() {
        val customProfile = AcousticProfile(id = 1L, name = "Pillow", whisperFloorDb = -36f, cueBoostDb = 4f)
        composeTestRule.setContent {
            ZenTheme {
                NightSetupScreen(
                    state =
                    NightSetupUiState(
                        loading = false,
                        profiles = listOf(customProfile),
                        choices = NightChoices(profileId = 1L),
                    ),
                    onBack = {},
                    onModeSelected = {},
                    onPlacementSelected = {},
                    onProfileSelected = {},
                    onConditioningChanged = {},
                    onStart = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("contract_pulses_1").performScrollTo().assertIsSelected()
        composeTestRule.onNodeWithText("Up to 3 chimes across three windows").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText("Theta shimmer")
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertIsSelected()
    }

    @Test
    fun beforeMark_includesTenMinuteBoundaryAndExcludesOtherMarksAndLaterEvents() {
        val mark = bookmark(300).copy(atWall = 1_000_000L)
        val boundary = chime(300).copy(atWall = 400_000L)
        val recent = boundary.copy(atWall = 999_999L)
        val events = listOf(
            recent,
            boundary,
            boundary.copy(atWall = 399_999L),
            mark.copy(atWall = 888_888L),
            boundary.copy(atWall = 1_000_000L),
            mark,
            boundary.copy(atWall = 1_000_001L),
        )
        assertThat(dev.zen.feature.liminal.ui.summary.precedingEvents(events, mark))
            .containsExactly(boundary, recent).inOrder()
    }

    @Test
    fun summary_firstLight_hidesTheChartUntilEvidenceIsRequested() {
        val memo = bookmark(304).copy(audioMemo = "night_1_2.m4a", rowId = 71L)
        val night = record(events = listOf(chime(300), memo)).copy(
            observation = NightAnchorObservation("q", 1L, 10L, 20L, 120_020L, 120_020L, "MOTION_QUIET", "QUIET", "MATTRESS", 1),
        )
        var state by mutableStateOf(
            NightSummaryUiState(
                loading = false,
                record = night,
                memos = listOf(VoiceMemoItem("night_1_2.m4a", memo.atWall, 1_000L, memo.rowId)),
            ),
        )
        val events = mutableListOf<String>()
        composeTestRule.setContent {
            ZenTheme {
                NightSummaryScreen(
                    state = state,
                    onDone = {},
                    onAdopt = {},
                    onTagToggled = {},
                    onNoteChange = {},
                    onSaveRecall = { events += "save" },
                    onLater = { events += "later" },
                    onUseDaytimeLight = { events += "day" },
                    onShowEvidence = { events += "evidence" },
                )
            }
        }
        composeTestRule.onNodeWithTag("summary_timeline").assertDoesNotExist()
        composeTestRule.onNodeWithTag("summary_done").assertDoesNotExist()
        composeTestRule.onNodeWithTag("summary_memo_${memo.rowId}").assertDoesNotExist()
        composeTestRule.onNodeWithText("Return anchor").assertDoesNotExist()
        composeTestRule.onNodeWithTag("recall_keep_recordings").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recall_save").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("recall_later").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("recall_daylight").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("recall_show_evidence").performScrollTo().performClick()
        assertThat(events).containsExactly("save", "later", "day", "evidence").inOrder()
        state = state.copy(evidenceRequested = true)
        composeTestRule.onNodeWithText("Return anchor").assertExists()
        composeTestRule.onNodeWithText("Sleep may have begun before or after this interval.").assertExists()
        composeTestRule.onNodeWithTag("summary_timeline").performScrollTo().assertIsDisplayed()
    }
}
