package dev.zen.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.app.navigation.ZenNavHost
import dev.zen.app.ui.home.HomeScreen
import dev.zen.app.ui.home.HomeViewModel
import dev.zen.app.ui.settings.SettingsViewModel
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.ThemeMode
import dev.zen.core.datastore.SettingsRepositoryImpl
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.testing.FakeActivePracticeCoordinator
import dev.zen.core.testing.FakeBellPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Settings for TalkBack (one target per switch row, a slider that says what it sets) and what each setting reaches. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SettingsAccessibilityTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val dataStoreScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        dataStoreScope.cancel()
    }

    private var watchSetupOpened = 0

    private fun openSettings(): SettingsRepositoryImpl {
        val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope, produceFile = { tempFolder.newFile("a11y.preferences_pb") })
        val settingsRepository = SettingsRepositoryImpl(dataStore)
        composeTestRule.setContent {
            ZenTheme {
                ZenNavHost(
                    navController = rememberNavController(),
                    featureEntries = emptySet(),
                    homeViewModelProvider = { remember { HomeViewModel(FakeActivePracticeCoordinator()) } },
                    settingsViewModelProvider = { remember { SettingsViewModel(settingsRepository, FakeBellPlayer(), FakeReliabilityChecker()) } },
                    onOpenWatchSetup = { watchSetupOpened++ },
                )
            }
        }
        composeTestRule.onNodeWithTag("home_settings_button").performClick()
        composeTestRule.waitForIdle()
        return settingsRepository
    }

    // The switch was a target of its own; the row's title and subtitle were separate, unlabelled stops.
    @Test
    fun aSwitchRow_isOneSwitchWithItsTitle_andTappingTheTitleToggles() = runTest {
        val repository = openSettings()
        val row = composeTestRule.onNodeWithTag("keep_screen_on_switch")
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        row.assert(hasText("Keep Screen On", substring = true))
        row.assertIsOn()

        composeTestRule.onNodeWithText("Keep Screen On").performClick()
        composeTestRule.waitForIdle()

        assertThat(repository.settings.first().keepScreenOn).isFalse()
    }

    @Test
    fun jumpMenuReachesAudio() = runTest {
        openSettings()
        composeTestRule.onNodeWithTag("settings_sections").performClick()
        composeTestRule.onNodeWithTag("settings_jump_2").performClick()
        composeTestRule.onNodeWithTag("settings_audio_scope").assertIsDisplayed()
    }

    @Test
    fun theBellVolumeSlider_saysWhatItSetsAndWhere() = runTest {
        openSettings()
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("bell_volume_slider"))
        composeTestRule.onNodeWithTag("bell_volume_slider")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Bell Volume")))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
    }

    // Dim After could be changed with the veil off, where it does nothing.
    @Test
    fun dimAfter_isOnlyOfferedWhileTheVeilIsOn() = runTest {
        openSettings()
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("dim_after_10"))
        composeTestRule.onNodeWithTag("dim_after_10").assertIsEnabled()

        composeTestRule.onNodeWithTag("zero_photon_veil_switch").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dim_after_10").assertIsNotEnabled()
    }

    // Nothing said the session settings and the bell settings leave a Liminal night alone.
    @Test
    fun theSettingsSayWhichPracticeTheyReach() = runTest {
        openSettings()
        composeTestRule.onNodeWithTag("keep_screen_on_switch").assert(hasText("night", substring = true))
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("settings_audio_scope"))
        composeTestRule.onNodeWithTag("settings_audio_scope").assert(hasText("sits only", substring = true))
    }

    // The watch setup sat at the bottom of Liminal's night plan, out of sight of anyone who only sits.
    @Test
    fun settingsPointToTheWatchSetup() = runTest {
        openSettings()
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("settings_watch_setup"))
        composeTestRule.onNodeWithText("mala bead", substring = true).assertExists()
        composeTestRule.onNodeWithTag("settings_watch_setup").performClick()
        assertThat(watchSetupOpened).isEqualTo(1)
    }

    @Test
    fun primitivePilot_quietHeaderPrimaryActionAxisAndNightSafeSheet_operateAndPersistLatch() = runTest {
        val repository = openSettings()

        composeTestRule.onNodeWithTag("settings_quiet_header").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_header_axis").assertExists()

        // Latch Night-safe light via the inline PrimaryAction, then inspect the NightSafeSheet.
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("settings_night_latch_primary_action"))
        composeTestRule.onNodeWithTag("settings_night_latch_primary_action")
            .assert(hasText("Keep night light on"))
            .performClick()
        composeTestRule.waitForIdle()
        assertThat(repository.settings.first().nightSafeLatched).isTrue()

        composeTestRule.onNodeWithTag("settings_open_sovereignty_sheet").performClick()
        composeTestRule.waitForIdle()

        // Sheet discloses legacy external-backup review instructions and strict-offline Data Layer status.
        composeTestRule.onNodeWithText("Google Drive", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Companion link unavailable in strict-offline mode", substring = true).assertIsDisplayed()

        // Release latch via "Use daytime light" PrimaryAction inside NightSafeSheet.
        composeTestRule.onNodeWithTag("sheet_night_latch_primary_action")
            .assert(hasText("Use daytime light"))
            .performClick()
        composeTestRule.waitForIdle()
        assertThat(repository.settings.first().nightSafeLatched).isFalse()

        composeTestRule.onNodeWithTag("night_safe_sheet_dismiss").performClick()
        composeTestRule.waitForIdle()
    }
}
