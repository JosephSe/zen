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

/** TalkBack on Settings: one target per switch row, and a slider that says what it sets. */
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
    fun theBellVolumeSlider_saysWhatItSetsAndWhere() = runTest {
        openSettings()
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("bell_volume_slider"))
        composeTestRule.onNodeWithTag("bell_volume_slider")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Bell Volume")))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
    }
}
