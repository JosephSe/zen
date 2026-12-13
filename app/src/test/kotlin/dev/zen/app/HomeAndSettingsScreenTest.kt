package dev.zen.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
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
import dev.zen.app.ui.home.HomeUiState
import dev.zen.app.ui.home.HomeViewModel
import dev.zen.app.ui.home.SanctumScreen
import dev.zen.app.ui.settings.SettingsViewModel
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.LightPolicy
import dev.zen.core.common.SanctumFace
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class HomeAndSettingsScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val dataStoreScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        dataStoreScope.cancel()
    }

    @Test
    fun homeToSettingsNavigation_togglesPersistInRepositoryAndRecreatedViewModel() = runTest {
        val prefsFile = tempFolder.newFile("ui_zen_settings.preferences_pb")
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { prefsFile },
            )
        val settingsRepository = SettingsRepositoryImpl(dataStore)
        val coordinator = FakeActivePracticeCoordinator()

        composeTestRule.setContent {
            ZenTheme {
                val navController = rememberNavController()
                ZenNavHost(
                    navController = navController,
                    featureEntries = emptySet(),
                    homeViewModelProvider = { remember { HomeViewModel(coordinator) } },
                    settingsViewModelProvider = { remember { SettingsViewModel(settingsRepository, FakeBellPlayer(), FakeReliabilityChecker()) } },
                )
            }
        }

        composeTestRule.onNodeWithTag("home_settings_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Settings").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auto_night_amber_switch").performClick()
        composeTestRule.onNodeWithTag("theme_mode_NIGHT_AMBER").performClick()
        composeTestRule.waitForIdle()

        val persisted = settingsRepository.settings.first()
        assertThat(persisted.autoNightAmber).isFalse()
        assertThat(persisted.theme).isEqualTo(ThemeMode.NIGHT_AMBER)

        // Navigate back to Home and re-open Settings so a fresh SettingsViewModel is created
        composeTestRule.onNodeWithTag("settings_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_settings_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("auto_night_amber_switch").assertIsOff()
        composeTestRule.onNodeWithTag("theme_mode_NIGHT_AMBER").assertIsSelected()

        val standaloneRecreatedVm = SettingsViewModel(settingsRepository, FakeBellPlayer(), FakeReliabilityChecker())
        assertThat(standaloneRecreatedVm.uiState.first { it.isLoaded }.settings).isEqualTo(persisted)
    }

    @Test
    fun homeScreen_sortsFeatureEntriesByOrder_andShowsActivePracticeBanner() {
        val secondEntry =
            object : FeatureEntry {
                override val id = "liminal"
                override val titleRes = R.string.settings_theme_night_amber
                override val subtitleRes = R.string.settings_auto_night_amber_subtitle
                override val icon = Icons.Rounded.AutoAwesome
                override val startRoute = "liminal"
                override val order = 20
            }
        val firstEntry =
            object : FeatureEntry {
                override val id = "sequences"
                override val titleRes = R.string.home_title
                override val subtitleRes = R.string.home_subtitle
                override val icon = Icons.Rounded.SelfImprovement
                override val startRoute = "sequences"
                override val order = 10
            }

        var returnedType: ActivePracticeType? = null

        composeTestRule.setContent {
            ZenTheme {
                HomeScreen(
                    featureEntries = listOf(secondEntry, firstEntry),
                    activePractice = ActivePracticeType.SEQUENCE,
                    onFeatureClick = {},
                    onReturnToActiveSession = { returnedType = it },
                    onOpenSettings = {},
                )
            }
        }

        val firstBounds = composeTestRule.onNodeWithTag("feature_card_sequences").fetchSemanticsNode().boundsInRoot
        val secondBounds = composeTestRule.onNodeWithTag("feature_card_liminal").fetchSemanticsNode().boundsInRoot
        assertThat(firstBounds.top).isLessThan(secondBounds.top)

        composeTestRule.onNodeWithTag("active_practice_banner").assertIsDisplayed().performClick()
        assertThat(returnedType).isEqualTo(ActivePracticeType.SEQUENCE)
    }

    @Test
    fun sanctum_inNightSafe_showsUseDaytimeLightOnBothSitAndTonight() {
        var face = androidx.compose.runtime.mutableStateOf(SanctumFace.SIT)
        var releases = 0
        composeTestRule.setContent {
            ZenTheme(lightPolicy = LightPolicy.NIGHT_SAFE, reducedMotion = true) {
                SanctumScreen(
                    uiState = HomeUiState(selectedFace = face.value, nightSafeLatched = false),
                    featureEntries = emptyList(),
                    onFeatureClick = {},
                    onSelectFace = { face.value = it },
                    onReturnToActiveSession = {},
                    onOpenSettings = {},
                    onStartSequence = { _, _ -> },
                    onOpenSequenceEditor = {},
                    onOpenStudio = {},
                    onOpenJournal = {},
                    onOpenNightSetup = {},
                    onArmTonight = {},
                    onHoldStart = {},
                    onHoldCancel = {},
                    onOpenCalibration = {},
                    onReleaseNightSafeLatch = { releases++ },
                )
            }
        }

        composeTestRule.onNodeWithTag("sanctum_scroll").performScrollToNode(hasTestTag("sanctum_use_daytime_light"))
        composeTestRule.onNodeWithTag("sanctum_use_daytime_light").assertIsDisplayed().performClick()
        assertThat(releases).isEqualTo(1)

        face.value = SanctumFace.TONIGHT
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sanctum_scroll").performScrollToNode(hasTestTag("sanctum_use_daytime_light"))
        composeTestRule.onNodeWithTag("sanctum_use_daytime_light").assertIsDisplayed().performClick()
        assertThat(releases).isEqualTo(2)
    }
}
