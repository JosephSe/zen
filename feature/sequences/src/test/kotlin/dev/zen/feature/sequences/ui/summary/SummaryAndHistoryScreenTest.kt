package dev.zen.feature.sequences.ui.summary

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.testing.SessionFixtures.record
import dev.zen.feature.sequences.ui.history.HistoryScreen
import dev.zen.feature.sequences.ui.history.HistoryUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class SummaryAndHistoryScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    // Plain Text in the hero style wrapped an h:mm:ss time onto two lines at 200 % font.
    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun summary_atDoubleFontScale_keepsTheMeditatedTimeOnOneLine() {
        val long = record(1L, meditatedMs = (2 * 3_600 + 34 * 60 + 56) * 1_000L)
        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                ZenTheme { SessionSummaryScreen(state = SessionSummaryUiState(loading = false, record = long), onDone = {}, onRepeat = { _, _ -> }) }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        composeTestRule.onNodeWithTag("summary_meditated").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertThat(layouts.single().lineCount).isEqualTo(1)
        assertThat(layouts.single().hasVisualOverflow).isFalse()
    }

    @Test
    fun summary_showsOutcomeTimeBreathsAndRepeat() {
        val repeated = mutableListOf<Pair<SequenceId, SadhanaDepth>>()
        var done = 0
        val completed = record(1L, meditatedMs = 1_234_000L).copy(totalBreathsCounted = 24, stagesPlanned = 3, stagesCompleted = 3)
        composeTestRule.setContent {
            ZenTheme {
                SessionSummaryScreen(
                    state = SessionSummaryUiState(loading = false, record = completed, depth = SadhanaDepth.SHORT),
                    onDone = { done++ },
                    onRepeat = { id, depth -> repeated += id to depth },
                )
            }
        }

        composeTestRule.onNodeWithTag("summary_title").assertTextEquals("Sit complete")
        composeTestRule.onNodeWithTag("summary_meditated").assertTextEquals("20:34")
        composeTestRule.onNodeWithText("24").assertIsDisplayed()
        composeTestRule.onNodeWithText("3 of 3").assertIsDisplayed()

        composeTestRule.onNodeWithTag("summary_repeat").performClick()
        composeTestRule.onNodeWithTag("summary_done").performClick()
        assertThat(repeated).containsExactly(SequenceId(7L) to SadhanaDepth.SHORT)
        assertThat(done).isEqualTo(1)
    }

    @Test
    fun summary_endedEarlyForADeletedSequence_hasNoRepeat() {
        val ended = record(2L, sequenceId = null).copy(outcome = SessionOutcome.ENDED_EARLY)
        composeTestRule.setContent {
            ZenTheme {
                SessionSummaryScreen(
                    state = SessionSummaryUiState(loading = false, record = ended),
                    onDone = {},
                    onRepeat = { _, _ -> },
                )
            }
        }

        composeTestRule.onNodeWithTag("summary_title").assertTextEquals("Sit ended")
        composeTestRule.onNodeWithTag("summary_repeat").assertDoesNotExist()
        composeTestRule.onNodeWithTag("summary_done").assertIsDisplayed()
    }

    @Test
    fun history_showsEmptyStateThenRowsWithTotals() {
        composeTestRule.setContent {
            ZenTheme {
                HistoryScreen(
                    state = HistoryUiState(loading = false, records = listOf(record(9L, 3_600_000L), record(8L, 600_000L))),
                    onBack = {},
                    zone = ZoneOffset.UTC,
                )
            }
        }

        composeTestRule.onNodeWithTag("history_totals").assertTextEquals("2 sits · 1 h 10 min")
        composeTestRule.onNodeWithTag("history_row_9").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sit 9").assertIsDisplayed()
        composeTestRule.onNodeWithText("1:00:00").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_empty").assertDoesNotExist()
    }

    @Test
    fun history_emptyState() {
        composeTestRule.setContent {
            ZenTheme {
                HistoryScreen(state = HistoryUiState(loading = false), onBack = {})
            }
        }
        composeTestRule.onNodeWithTag("history_empty").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun history_swipeLongPressAndTalkBack_allDeleteTheSit() {
        val deleted = mutableListOf<Long>()
        composeTestRule.setContent {
            ZenTheme {
                HistoryScreen(
                    state = HistoryUiState(loading = false, records = listOf(record(9L), record(8L))),
                    onBack = {},
                    onDelete = { deleted += it },
                )
            }
        }

        composeTestRule.onNodeWithTag("history_row_9").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_row_8").performTouchInput { longClick() }
        composeTestRule.onNodeWithTag("deletable_row_menu_delete").performClick()
        // TalkBack focuses the row's own node, so that node must carry both the text and Delete.
        val row8 = composeTestRule.onNodeWithTag("history_row_8")
        row8.assert(hasText("Sit 8"))
        row8.performCustomAccessibilityActionWithLabel("Delete")

        assertThat(deleted).containsExactly(9L, 8L, 8L).inOrder()
    }

    @Test
    fun history_pendingDelete_offersUndo() {
        val undone = mutableListOf<Long>()
        composeTestRule.setContent {
            ZenTheme {
                HistoryScreen(
                    state = HistoryUiState(loading = false, records = listOf(record(8L)), pendingDelete = record(9L)),
                    onBack = {},
                    onUndoDelete = { undone += it },
                )
            }
        }

        composeTestRule.onNodeWithText("Deleted · Sit 9").assertIsDisplayed()
        composeTestRule.onNodeWithText("Undo").performClick()
        composeTestRule.waitForIdle()

        assertThat(undone).containsExactly(9L)
    }
}
