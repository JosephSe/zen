package dev.zen.feature.sequences.ui.list

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.feature.sequences.data.SequenceTemplates
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.testing.FakeSequenceRepository
import dev.zen.feature.sequences.testing.FakeSessionController
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SequencesListScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val started = mutableListOf<Pair<SequenceId, SadhanaDepth>>()

    private fun showKriya(mutedOutput: AudioOutput? = null) {
        val kriya =
            SequenceTemplates.kriyaSadhana().let { template ->
                template.copy(id = SequenceId(5L), stages = template.stages.mapIndexed { i, stage: Stage -> stage.copy(id = StageId(i + 1L)) })
            }
        composeTestRule.setContent {
            ZenTheme {
                SequencesListScreen(
                    uiState = SequencesListUiState(isLoading = false, cards = listOf(kriya.toCard()), mutedOutput = mutedOutput),
                    onBack = {},
                    onOpenSequence = {},
                    onNewSequence = {},
                    onStartSequence = { id, depth -> started += id to depth },
                    onDuplicate = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onUndoDelete = { _ -> },
                    onUndoDismissed = { _ -> },
                )
            }
        }
    }

    // Settings and the bell sheet warned of a muted stream, but not the places a sit starts from.
    @Test
    fun aMutedBellStream_isShownOnTheList_andOnTheStartSheet() {
        showKriya(mutedOutput = AudioOutput.ALARM)

        composeTestRule.onNodeWithTag("sequences_muted_output").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Choose depth and start Kriya Sadhana").performClick()
        composeTestRule.onNode(hasTestTag("muted_output_warning") and hasAnyAncestor(hasTestTag("start_depth_sheet"))).assertExists()
    }

    @Test
    fun noWarning_whenTheBellStreamIsAudible() {
        showKriya()

        composeTestRule.onNodeWithTag("sequences_muted_output").assertDoesNotExist()
        composeTestRule.onNodeWithTag("muted_output_warning").assertDoesNotExist()
    }

    @Test
    fun aSecondSameNamedDelete_showsItsOwnSnackbar_andUndoNamesIt() {
        var state by mutableStateOf(SequencesListUiState(isLoading = false, recentlyDeleted = DeletedSequence(1L, "Calm")))
        val undone = mutableListOf<Long>()
        composeTestRule.setContent {
            ZenTheme {
                SequencesListScreen(
                    uiState = state,
                    onBack = {},
                    onOpenSequence = {},
                    onNewSequence = {},
                    onStartSequence = { _, _ -> },
                    onDuplicate = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onUndoDelete = { undone += it },
                    onUndoDismissed = {},
                )
            }
        }
        composeTestRule.onNodeWithText("Undo").assertIsDisplayed()

        state = state.copy(recentlyDeleted = DeletedSequence(2L, "Calm"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Undo").performClick()

        assertThat(undone).containsExactly(2L)
    }

    // Only Home led back to a running sit; the list, where it was started, did not.
    @Test
    fun aRunningSit_showsABannerThatLeadsBackToIt() {
        var returned = 0
        composeTestRule.setContent {
            ZenTheme {
                SequencesListScreen(
                    uiState = SequencesListUiState(isLoading = false, sitRunning = true),
                    onBack = {},
                    onOpenSequence = {},
                    onNewSequence = {},
                    onStartSequence = { _, _ -> },
                    onDuplicate = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onUndoDelete = { _ -> },
                    onUndoDismissed = { _ -> },
                    onReturnToSession = { returned++ },
                )
            }
        }
        composeTestRule.onNodeWithTag("sequences_return_banner").performClick()
        assertThat(returned).isEqualTo(1)
    }

    @Test
    fun playButton_isTheOneTapDailyBypass() {
        showKriya()

        composeTestRule.onNodeWithTag("sequence_start_5").performClick()

        assertThat(started).containsExactly(SequenceId(5L) to SadhanaDepth.DAILY)
        composeTestRule.onNodeWithTag("start_depth_sheet").assertDoesNotExist()
    }

    @Test
    fun studioDepthStartsExactlyTheSelectedVariant() {
        showKriya()
        composeTestRule.onNodeWithTag("sadhana_depth_DEEP").performClick()
        composeTestRule.onNodeWithTag("sadhana_depth_DEEP").assertIsSelected()
        composeTestRule.onNodeWithTag("sequence_start_5").performClick()
        assertThat(started).containsExactly(SequenceId(5L) to SadhanaDepth.DEEP)
    }

    @Test
    fun depthButton_opensTheStartSheet_previewingEachDepth() {
        showKriya()

        composeTestRule.onNodeWithContentDescription("Choose depth and start Kriya Sadhana").performClick()
        composeTestRule.onNodeWithTag("start_depth_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithText("Start Kriya Sadhana").assertIsDisplayed()

        composeTestRule.onNodeWithTag("depth_DEEP").performClick()
        // Hong-Sau 10 → 15 min, Kriya Pranayama 24 → 48 breaths, Paravastha 15 → 22:30.
        composeTestRule.onNodeWithText("10:00 → 15:00").assertIsDisplayed()
        composeTestRule.onNodeWithText("24 → 48").assertIsDisplayed()
        composeTestRule.onNodeWithText("15:00 → 22:30").assertIsDisplayed()
        composeTestRule.onNodeWithTag("depth_total").assertTextEquals("47 min timed · 51 breaths · open rest")

        composeTestRule.onNodeWithTag("start_sheet_start").performClick()
        assertThat(started).containsExactly(SequenceId(5L) to SadhanaDepth.DEEP)
    }

    @Test
    fun sequenceChip_exposesTabRoleAndSelectedSemantics() {
        showKriya()

        composeTestRule.onNodeWithTag("sequence_card_5")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assertIsSelected()
    }

    @Test
    fun leavingRoute_clearsPendingDeleteWhenNotChangingConfigurations() {
        val repo = FakeSequenceRepository()
        val vm =
            SequencesListViewModel(
                repository = repo,
                settingsRepository = FakeSettingsRepository(),
                bellPlayer = FakeBellPlayer(),
                sessions = FakeSessionController(FakeClock()),
            )
        var show by mutableStateOf(true)
        composeTestRule.setContent {
            ZenTheme {
                if (show) {
                    SequencesListRouteScreen(
                        viewModel = vm,
                        onBack = {},
                        onOpenSequence = {},
                        onNewSequence = {},
                        onStartSequence = { _, _ -> },
                        onOpenHistory = {},
                    )
                }
            }
        }
        composeTestRule.runOnIdle {
            val saved = kotlinx.coroutines.runBlocking { repo.save(SequenceTemplates.quickCalm()) }
            vm.delete(saved.id)
        }
        composeTestRule.waitForIdle()
        assertThat(vm.uiState.value.recentlyDeleted).isNotNull()

        show = false
        composeTestRule.waitForIdle()
        assertThat(vm.uiState.value.recentlyDeleted).isNull()
    }
}
