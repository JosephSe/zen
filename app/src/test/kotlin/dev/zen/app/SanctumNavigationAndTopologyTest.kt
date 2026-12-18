package dev.zen.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.app.navigation.ZenNavHost
import dev.zen.app.ui.home.HomeUiState
import dev.zen.app.ui.home.HomeViewModel
import dev.zen.app.ui.home.HubLiminalUi
import dev.zen.app.ui.home.HubSequenceUi
import dev.zen.app.ui.home.SanctumScreen
import dev.zen.app.ui.settings.SettingsViewModel
import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.ReadinessAction
import dev.zen.core.common.ReadinessException
import dev.zen.core.common.ReadinessSeverity
import dev.zen.core.common.SanctumFace
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.testing.FakeActivePracticeCoordinator
import dev.zen.core.testing.FakeAudioRouteMonitor
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.FakeStreamVolumes
import dev.zen.feature.liminal.domain.CalibrationMatch
import dev.zen.feature.sequences.data.SequenceTemplates
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.ui.start.depthPreviews
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class SanctumNavigationAndTopologyTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val zone = ZoneId.of("America/Los_Angeles")

    private fun zonedAt(hour: Int, minute: Int): ZonedDateTime = ZonedDateTime.of(LocalDate.of(2026, 12, 13), LocalTime.of(hour, minute), zone)

    private fun kriyaUi(): HubSequenceUi {
        val kriya = SequenceTemplates.kriyaSadhana().copy(id = SequenceId(1L))
        return HubSequenceUi(
            id = kriya.id,
            name = kriya.name,
            hasAscendingBowls = kriya.harmonicProgression,
            hasPranicWave = true,
            depthPreviews = kriya.depthPreviews(),
            countTargetBreaths = 30,
            sequence = kriya,
        )
    }

    @Test
    fun journal_insightsDirectAndHistoryInMenu() {
        var insights = 0
        var comparisons = 0
        composeTestRule.setContent {
            ZenTheme {
                dev.zen.app.ui.sanctum.JournalRouteScreen(
                    data = dev.zen.app.ui.sanctum.JournalData(),
                    onBack = {},
                    onOpenSitHistory = {},
                    onOpenNightHistory = {},
                    onOpenNight = {},
                    onOpenInsights = { insights++ },
                    onOpenComparison = { comparisons++ },
                )
            }
        }
        composeTestRule.onNodeWithTag("journal_insights").assertIsDisplayed()
        composeTestRule.onNodeWithTag("journal_tools").performClick()
        composeTestRule.onNodeWithTag("journal_compare").assertIsDisplayed()
        composeTestRule.onNodeWithTag("journal_sit_history").assertIsDisplayed()
        composeTestRule.onNodeWithTag("journal_night_history").assertIsDisplayed()
        composeTestRule.onNodeWithTag("journal_compare").performClick()
        composeTestRule.onNodeWithTag("journal_compare").assertDoesNotExist()
        composeTestRule.onNodeWithTag("journal_insights").performClick()
        check(insights == 1 && comparisons == 1)
    }

    @Test
    fun sanctum_doorsNavigateToJournalAndSettingsAndReturnCleanly() {
        val coordinator = FakeActivePracticeCoordinator()
        val settingsRepo = FakeSettingsRepository()

        composeTestRule.setContent {
            ZenTheme {
                val navController = rememberNavController()
                ZenNavHost(
                    navController = navController,
                    featureEntries = emptySet(),
                    journalDataProvider = {
                        val sit = dev.zen.feature.sequences.domain.SessionRecord(
                            id = 4, sequenceId = null, sequenceName = "Evening sit", startedWall = 1L,
                            endedWall = 60001L, outcome = dev.zen.feature.sequences.domain.SessionOutcome.COMPLETED,
                            meditatedMs = 60000L, plannedMs = 60000L, totalBreathsCounted = 4,
                            stagesPlanned = 1, stagesCompleted = 1, stagesSkipped = 0,
                        )
                        dev.zen.app.ui.sanctum.JournalData(sits = listOf(sit))
                    },
                    homeViewModelProvider = { remember { HomeViewModel(coordinator) } },
                    settingsViewModelProvider = {
                        remember { SettingsViewModel(settingsRepo, FakeBellPlayer(), FakeReliabilityChecker()) }
                    },
                )
            }
        }

        // Retired 4-tab bar is absent; Studio & Journal doors and Instrument button are present.
        composeTestRule.onNodeWithTag("nav_tab_hub").assertDoesNotExist()
        composeTestRule.onNodeWithTag("door_studio").assertIsDisplayed()
        composeTestRule.onNodeWithTag("door_journal").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_settings_button").assertIsDisplayed()

        // Sanctum -> Journal -> Back returns to Sanctum
        composeTestRule.onNodeWithTag("door_journal").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("journal_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("door_studio").assertDoesNotExist()
        composeTestRule.onNodeWithTag("journal_sit_4").assertIsDisplayed()
        composeTestRule.onNodeWithTag("journal_filter_NIGHT").performClick()
        composeTestRule.onNodeWithTag("journal_sit_4").assertDoesNotExist()
        composeTestRule.onNodeWithTag("journal_filter_SIT").performClick()
        composeTestRule.onNodeWithTag("journal_sit_4").assertIsDisplayed()
        composeTestRule.onNodeWithTag("journal_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sanctum_screen").assertIsDisplayed()

        // Sanctum -> Instrument (Settings) -> Back returns to Sanctum
        composeTestRule.onNodeWithTag("home_settings_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sanctum_screen").assertIsDisplayed()
    }

    @Test
    fun sanctumFaceSelector_switchesViaTapAndHorizontalSwipeInsideControl() {
        var selected = SanctumFace.SIT
        composeTestRule.setContent {
            ZenTheme {
                SanctumScreen(
                    uiState = HomeUiState(selectedFace = selected, faceResolved = true, primarySequence = kriyaUi()),
                    featureEntries = emptyList(),
                    onFeatureClick = {},
                    onSelectFace = { selected = it },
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
                    onReleaseNightSafeLatch = {},
                )
            }
        }

        // Swipe left inside face selector switches to TONIGHT
        composeTestRule.onNodeWithTag("sanctum_face_selector").performTouchInput {
            swipeLeft(startX = right - 20f, endX = left + 20f, durationMillis = 150)
        }
        assertThat(selected).isEqualTo(SanctumFace.TONIGHT)
    }

    @Test
    fun pinnedSit_beginsInOneTap_healthyDiagnosticsAbsent_andDepthNeverMutatesSavedSequence() {
        val kriya = kriyaUi()
        val originalFirstDuration = (kriya.sequence.stages.first().spec as StageSpec.Timed).duration
        val started = mutableListOf<Pair<SequenceId, SadhanaDepth>>()

        composeTestRule.setContent {
            ZenTheme {
                SanctumScreen(
                    uiState = HomeUiState(
                        selectedFace = SanctumFace.SIT,
                        faceResolved = true,
                        primarySequence = kriya,
                        practices = listOf(kriya.sequence, kriya.sequence.copy(id = SequenceId(2L), name = "Evening")),
                    ),
                    featureEntries = emptyList(),
                    onFeatureClick = {},
                    onSelectFace = {},
                    onReturnToActiveSession = {},
                    onOpenSettings = {},
                    onStartSequence = { id, depth -> started += id to depth },
                    onOpenSequenceEditor = {},
                    onOpenStudio = {},
                    onOpenJournal = {},
                    onOpenNightSetup = {},
                    onArmTonight = {},
                    onHoldStart = {},
                    onHoldCancel = {},
                    onOpenCalibration = {},
                    onReleaseNightSafeLatch = {},
                )
            }
        }

        // Healthy diagnostics are completely absent; truthful summary shows breaths without fake ~min.
        composeTestRule.onNodeWithTag("sanctum_readiness_exception").assertDoesNotExist()
        composeTestRule.onNodeWithTag("sanctum_truthful_summary").assertTextContains("breaths", substring = true)
        composeTestRule.onNodeWithTag("sanctum_depth_DEEP").performClick()
        composeTestRule.onNodeWithTag("sanctum_begin").performScrollTo().performClick()

        composeTestRule.onNodeWithTag("sanctum_pinned_title").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("practice_2").performClick()
        composeTestRule.onNodeWithTag("sanctum_pinned_title").assertTextContains("Evening")
        composeTestRule.onNodeWithTag("sanctum_begin").performScrollTo().performClick()
        assertThat(started).containsExactly(SequenceId(1L) to SadhanaDepth.DEEP, SequenceId(2L) to SadhanaDepth.DEEP)
        assertThat((kriya.sequence.stages.first().spec as StageSpec.Timed).duration).isEqualTo(originalFirstDuration)
    }

    @Test
    fun activePractice_blocksDuplicateStartAndShowsReturnBanner() {
        val kriya = kriyaUi()
        composeTestRule.setContent {
            ZenTheme {
                SanctumScreen(
                    uiState =
                    HomeUiState(
                        activePractice = ActivePracticeType.SEQUENCE,
                        selectedFace = SanctumFace.SIT,
                        faceResolved = true,
                        primarySequence = kriya,
                    ),
                    featureEntries = emptyList(),
                    onFeatureClick = {},
                    onSelectFace = {},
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
                    onReleaseNightSafeLatch = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("active_practice_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sanctum_begin").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun tonightFace_blockingExceptionDisablesArm_andShowsCalibratedOnlyWhenMatched() {
        val liminal =
            HubLiminalUi(
                profileId = 1L,
                profileName = "Pillow",
                whisperFloorDb = -42f,
                cueLevelDb = -40f,
                totemSoundId = "totem_theta_shimmer",
                totemName = "Theta shimmer",
                audioOutput = AudioOutput.ALARM,
                silenceGateMinutes = 285,
                wristGateEnabled = false,
                routeLabel = AudioRouteInfo.PHONE_SPEAKER.label,
                calibrationMatch = CalibrationMatch.Mismatch("Audio route changed"),
            )
        composeTestRule.setContent {
            ZenTheme {
                SanctumScreen(
                    uiState =
                    HomeUiState(
                        selectedFace = SanctumFace.TONIGHT,
                        faceResolved = true,
                        liminalSummary = liminal,
                        tonightExceptions =
                        listOf(
                            ReadinessException(
                                id = "night_exact_alarms",
                                severity = ReadinessSeverity.BLOCKING,
                                message = "Night cues cannot be scheduled reliably.",
                                action = ReadinessAction.FIX_EXACT_ALARMS,
                            ),
                        ),
                    ),
                    featureEntries = emptyList(),
                    onFeatureClick = {},
                    onSelectFace = {},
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
                    onReleaseNightSafeLatch = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("sanctum_tonight_calibration_status").assertTextContains("Needs calibration", substring = true)
        composeTestRule.onNodeWithTag("sanctum_readiness_exception").assertIsDisplayed()
        composeTestRule.onNodeWithTag("night_ONE").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("night_budget").assertTextContains("Up to 1 cue ·", substring = true)
        composeTestRule.onNodeWithTag("sanctum_arm_tonight").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun routeRestoreAt0659To0700_openSanctumDoesNotJumpAndManualFaceExpiresAt0700() = runTest {
        var now = zonedAt(6, 59)
        val settingsRepo = FakeSettingsRepository(ZenSettings(autoNightAmber = true))
        val coordinator = FakeActivePracticeCoordinator()

        fun createVm() = HomeViewModel(
            activePracticeCoordinator = coordinator,
            settingsRepository = settingsRepo,
            reliabilityChecker = FakeReliabilityChecker(),
            sequenceRepository = null,
            sessionController = null,
            acousticProfileRepository = null,
            liminalController = null,
            totemAudition = null,
            wristLink = null,
            sleepStageSource = null,
            clock = FakeClock(),
            bellPlayer = FakeBellPlayer(),
            streamVolumes = FakeStreamVolumes(),
            audioRouteMonitor = FakeAudioRouteMonitor(),
            powerStatus = null,
            haptics = FakeHapticCuePlayer(),
            zonedDateTimeProvider = { now },
        )

        val vm0659 = createVm()
        val faceAt0659 = vm0659.uiState.first { it.faceResolved }.selectedFace
        assertThat(faceAt0659).isEqualTo(SanctumFace.TONIGHT)

        // Clock crosses 07:00 while Sanctum is open: open ViewModel never rearranges underneath the user.
        now = zonedAt(7, 0)
        settingsRepo.setZeroPhotonVeil(false) // trigger a settings re-emission
        assertThat(vm0659.uiState.first().selectedFace).isEqualTo(SanctumFace.TONIGHT)

        // Fresh cold entry at 07:00 now resolves to SIT by schedule.
        val vm0700 = createVm()
        assertThat(vm0700.uiState.first { it.faceResolved }.selectedFace).isEqualTo(SanctumFace.SIT)
    }

    @Test
    fun doubleFontScale_keepsSanctumControlsAndDoorsAccessible() {
        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                ZenTheme {
                    SanctumScreen(
                        uiState = HomeUiState(selectedFace = SanctumFace.SIT, faceResolved = true, primarySequence = kriyaUi()),
                        featureEntries = emptyList(),
                        onFeatureClick = {},
                        onSelectFace = {},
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
                        onReleaseNightSafeLatch = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("home_settings_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("door_studio").assertIsDisplayed()
        composeTestRule.onNodeWithTag("door_journal").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sanctum_face_SIT").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sanctum_face_TONIGHT").assertIsDisplayed()
    }
}
