package dev.zen.feature.liminal.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.StreamStep
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.ui.calibration.CalibrationPhase
import dev.zen.feature.liminal.ui.calibration.CalibrationScreen
import dev.zen.feature.liminal.ui.calibration.CalibrationUiState
import dev.zen.feature.liminal.ui.home.LiminalHomeScreen
import dev.zen.feature.liminal.ui.home.LiminalHomeUiState
import dev.zen.feature.liminal.ui.profile.AcousticProfileScreen
import dev.zen.feature.liminal.ui.profile.AcousticProfileUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-rUS")
class LiminalScreensTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val pillow = AcousticProfile(id = 1L, name = "Next to Pillow (Quiet)", whisperFloorDb = -42f, cueBoostDb = 2f, calibratedStreamStep = 1)

    private fun calibration(phase: CalibrationPhase, events: MutableList<String>) {
        composeTestRule.setContent {
            CalibrationScreen(
                state = CalibrationUiState(loading = false, profile = pillow, streamStep = StreamStep(2, 7), phase = phase),
                onStart = { events += "start" },
                onTap = { events += "tap" },
                onPreview = { events += "preview" },
                onSave = { events += "save" },
                onRetry = { events += "retry" },
                onUseLoudest = { events += "loudest" },
                onCancel = { events += "cancel" },
            )
        }
    }

    @Test
    fun calibration_instructionsShowTheSystemStepAndStart() {
        val events = mutableListOf<String>()
        calibration(CalibrationPhase.Ready, events)
        composeTestRule.onNodeWithTag("calibration_stream_step").assertTextEquals("Now: step 2 of 7")
        composeTestRule.onNodeWithTag("calibration_start").performClick()
        assertThat(events).containsExactly("start")
    }

    @Test
    fun calibration_theWholeDarkScreenIsTheTapTarget() {
        val events = mutableListOf<String>()
        calibration(CalibrationPhase.Playing(3, -45f), events)
        composeTestRule.onNodeWithTag("calibration_tap_area").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("calibration_start").assertDoesNotExist()
        assertThat(events).containsExactly("tap")
    }

    @Test
    fun calibration_capturedShowsFloorCueAndActions() {
        val events = mutableListOf<String>()
        calibration(CalibrationPhase.Captured(-42f), events)
        composeTestRule.onNodeWithTag("calibration_captured").assertTextEquals("−42 dB (0.8 % of full volume)")
        composeTestRule.onNodeWithText("Ghost Chimes will play at −40 dB, +2 dB above it.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("calibration_preview").performClick()
        composeTestRule.onNodeWithTag("calibration_save").performClick()
        assertThat(events).containsExactly("preview", "save").inOrder()
    }

    @Test
    fun calibration_exhaustedOffersRetryAndLoudest() {
        val events = mutableListOf<String>()
        calibration(CalibrationPhase.Exhausted, events)
        composeTestRule.onNodeWithTag("calibration_use_loudest").performClick()
        composeTestRule.onNodeWithTag("calibration_retry").performClick()
        assertThat(events).containsExactly("loudest", "retry").inOrder()
    }

    @Test
    fun home_listsProfilesWithLevelsAndOpensThem() {
        val opened = mutableListOf<Long>()
        var created = 0
        composeTestRule.setContent {
            ZenTheme {
                LiminalHomeScreen(
                    state = LiminalHomeUiState(loading = false, profiles = listOf(pillow)),
                    onBack = {},
                    onOpenProfile = { opened += it },
                    onNewProfile = { created++ },
                )
            }
        }
        composeTestRule.onNodeWithText("Theta shimmer · floor −42 dB · chime −40 dB").assertIsDisplayed()
        composeTestRule.onNodeWithTag("liminal_profile_1").performClick()
        composeTestRule.onNodeWithTag("liminal_new_profile").performClick()
        assertThat(opened).containsExactly(1L)
        assertThat(created).isEqualTo(1)
    }

    @Test
    fun profile_showsFloorWarnsOnStreamChangeAndHidesDeleteForTheLastProfile() {
        val events = mutableListOf<String>()
        composeTestRule.setContent {
            ZenTheme {
                AcousticProfileScreen(
                    state =
                    AcousticProfileUiState(
                        loading = false,
                        profile = pillow,
                        nameInput = pillow.name,
                        streamStep = StreamStep(3, 7),
                        canDelete = false,
                    ),
                    onBack = {},
                    onNameChange = {},
                    onTotemSelected = { events += it },
                    onOutputSelected = {},
                    onBoostCommitted = {},
                    onTest = { events += "test" },
                    onCalibrate = { events += "calibrate" },
                    onDelete = { events += "delete" },
                )
            }
        }
        composeTestRule.onNodeWithTag("profile_floor").assertTextEquals("−42 dB (0.8 % of full volume)")
        composeTestRule.onNodeWithTag("profile_stream_warning").assertExists()
        composeTestRule.onNodeWithTag("profile_delete").assertDoesNotExist()
        composeTestRule.onNodeWithTag("profile_totem_totem_crystal_drop").performClick()
        composeTestRule.onNodeWithTag("profile_calibrate").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("profile_test").performScrollTo().performClick()
        assertThat(events).containsExactly("totem_crystal_drop", "calibrate", "test").inOrder()
    }

    // A calibrated profile took a pillow-side calibration to make; one stray tap deleted it.
    @Test
    fun profile_deleteAsksFirst_andOnlyTheConfirmationDeletes() {
        var deletes = 0
        composeTestRule.setContent {
            ZenTheme {
                AcousticProfileScreen(
                    state = AcousticProfileUiState(loading = false, profile = pillow, nameInput = pillow.name, streamStep = StreamStep(1, 7), canDelete = true),
                    onBack = {},
                    onNameChange = {},
                    onTotemSelected = {},
                    onOutputSelected = {},
                    onBoostCommitted = {},
                    onTest = {},
                    onCalibrate = {},
                    onDelete = { deletes++ },
                )
            }
        }
        composeTestRule.onNodeWithTag("profile_delete").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("profile_delete_cancel").performClick()
        assertThat(deletes).isEqualTo(0)
        composeTestRule.onNodeWithTag("profile_delete_confirm").assertDoesNotExist()

        composeTestRule.onNodeWithTag("profile_delete").performScrollTo().performClick()
        assertThat(deletes).isEqualTo(0)
        composeTestRule.onNodeWithTag("profile_delete_confirm").performClick()
        assertThat(deletes).isEqualTo(1)
    }
}
