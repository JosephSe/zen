package dev.zen.feature.sequences.ui.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.testing.FakeSessionHistoryRepository
import dev.zen.feature.sequences.testing.SessionFixtures.record
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** History screen and its real ViewModel together: the row really leaves the list and comes back. */
@RunWith(AndroidJUnit4::class)
class HistoryDeleteFlowTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun swipeThenUndo_theSitComesBackAndStays() {
        val repo = FakeSessionHistoryRepository(listOf(record(9L), record(8L)))
        val viewModel = HistoryViewModel(repo, CoroutineScope(Dispatchers.Unconfined))
        composeTestRule.setContent {
            ZenTheme { HistoryRouteScreen(viewModel = viewModel, onBack = {}) }
        }

        composeTestRule.onNodeWithTag("history_row_9").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_row_9").assertDoesNotExist()
        composeTestRule.onNodeWithText("Undo").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("history_row_9").assertIsDisplayed()
        assertThat(repo.deleted).isEmpty()
    }
}
