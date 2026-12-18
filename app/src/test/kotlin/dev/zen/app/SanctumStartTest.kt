package dev.zen.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.app.ui.home.HomeUiState
import dev.zen.app.ui.home.HubLiminalUi
import dev.zen.app.ui.home.HubSequenceUi
import dev.zen.app.ui.home.NightLevel
import dev.zen.app.ui.home.SanctumScreen
import dev.zen.core.common.AudioOutput
import dev.zen.core.common.SanctumFace
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.liminal.domain.CalibrationMatch
import dev.zen.feature.sequences.data.SequenceTemplates
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.RoundStep
import dev.zen.feature.sequences.domain.RunPlan
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionPlan
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.toSessionPlan
import dev.zen.feature.sequences.ui.start.depthPreviews
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class SanctumStartTest {
    @get:Rule
    val compose = createComposeRule()

    private val restoration = StateRestorationTester(compose)

    @After
    fun clearApproval() = RunPlan.clear()

    @Test
    fun savedQuietCanArmWithoutEnablingChimes() {
        checkQuietArm(saved = true)
    }

    @Test
    fun quietSelectedForOneNightCanArmWithoutCalibration() {
        checkQuietArm(saved = false)
    }

    private fun checkQuietArm(saved: Boolean) {
        val armed = mutableListOf<NightLevel>()
        val state = HomeUiState(
            selectedFace = SanctumFace.TONIGHT,
            faceResolved = true,
            captureOnly = saved,
            liminalSummary = HubLiminalUi(
                profileId = 1L,
                profileName = "Pillow",
                whisperFloorDb = -42f,
                cueLevelDb = -40f,
                totemSoundId = "totem_theta_shimmer",
                totemName = "Theta shimmer",
                audioOutput = AudioOutput.ALARM,
                silenceGateMinutes = 285,
                wristGateEnabled = false,
                calibrationMatch = if (saved) CalibrationMatch.Matched else CalibrationMatch.UnverifiedLegacy,
            ),
        )
        var detents = 0
        showSanctum(state, onArm = { armed += it }, onDetent = { detents++ })
        if (!saved) {
            val quiet = compose.onNodeWithTag("night_QUIET")
            quiet.performScrollTo().performClick()
            quiet.performScrollTo().performClick()
            compose.runOnIdle { assertThat(detents).isEqualTo(1) }
        }
        compose.onNodeWithTag("sanctum_arm_tonight").assertIsEnabled().performSemanticsAction(SemanticsActions.OnLongClick)
        assertThat(armed).containsExactly(NightLevel.QUIET)
    }

    @Test
    fun approvedFitIsConsumedOnceAtTheApprovedDepth() {
        val plan = beginAfterFit()
        assertThat(plan.plannedMs).isEqualTo(12.minutes.inWholeMilliseconds)
        assertThat(RunPlan.peek(plan.sequenceId.value)).isNull()
    }

    @Test
    fun changingDepthAfterApprovalStartsTheSixRoundsShownOnTheStave() {
        val plan = beginAfterFit {
            compose.onNodeWithTag("sanctum_depth_DEEP").performScrollTo().performClick()
            compose.onNodeWithTag("score_item_0").assertContentDescriptionContains("repeat 6 rounds", substring = true)
        }
        assertThat(plan.depth).isEqualTo(SadhanaDepth.DEEP)
        // Six whole rounds followed by one timed closing stage.
        assertThat(plan.stages).hasSize(7)
    }

    @Test
    fun restoringTheApprovedPreviewStillStartsTheFourRoundsShown() {
        val plan = beginAfterFit {
            // Simulate loss of process-local state while Compose restores the saved preview.
            RunPlan.clear()
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithTag("score_item_0").assertContentDescriptionContains("repeat 4 rounds", substring = true)
        }
        assertThat(plan.plannedMs).isEqualTo(12.minutes.inWholeMilliseconds)
    }

    private fun beginAfterFit(afterApproval: () -> Unit = {}): SessionPlan {
        val bell = Bell("bowl_soft")
        val rounds = StageSpec.Rounds(steps = listOf(RoundStep("Breath", 2.minutes)), rounds = 6)
        val sequence = SequenceTemplates.kriyaSadhana().copy(
            id = SequenceId(7L),
            prepDuration = Duration.ZERO,
            stages = listOf(
                Stage(StageId(1), "Rounds", rounds, bell),
                Stage(StageId(2), "Close", StageSpec.Timed(4.minutes), bell),
            ),
        )
        val primary = HubSequenceUi(
            id = sequence.id,
            name = sequence.name,
            hasAscendingBowls = sequence.harmonicProgression,
            hasPranicWave = false,
            depthPreviews = sequence.depthPreviews(),
            countTargetBreaths = null,
            sequence = sequence,
        )
        var started: SessionPlan? = null
        showSanctum(
            HomeUiState(primarySequence = primary, faceResolved = true),
            onStart = { id, depth ->
                // Consume the same one-shot approval as SessionControllerImpl.start.
                started = sequence.toSessionPlan(depth, roundCaps = RunPlan.take(id.value))
            },
        )
        val row = compose.onNodeWithTag("score_item_0")
        row.performScrollTo().performClick()
        compose.onNodeWithTag("fit_budget_12").performScrollTo().performClick()
        compose.onNodeWithTag("fit_approve").performScrollTo().performClick()
        row.assertContentDescriptionContains("repeat 4 rounds", substring = true)
        afterApproval()
        compose.onNodeWithTag("sanctum_begin").performClick()
        return checkNotNull(started)
    }

    private fun showSanctum(
        state: HomeUiState,
        onArm: (NightLevel) -> Unit = {},
        onDetent: () -> Unit = {},
        onStart: (SequenceId, SadhanaDepth) -> Unit = { _, _ -> },
    ) {
        restoration.setContent {
            ZenTheme {
                SanctumScreen(
                    uiState = state,
                    featureEntries = emptyList(),
                    onFeatureClick = {},
                    onSelectFace = {},
                    onReturnToActiveSession = {},
                    onOpenSettings = {},
                    onStartSequence = onStart,
                    onOpenSequenceEditor = {},
                    onOpenStudio = {},
                    onOpenJournal = {},
                    onOpenNightSetup = {},
                    onArmTonight = onArm,
                    onDetent = onDetent,
                    onHoldStart = {},
                    onHoldCancel = {},
                    onOpenCalibration = {},
                    onReleaseNightSafeLatch = {},
                )
            }
        }
    }
}
