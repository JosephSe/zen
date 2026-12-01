package dev.zen.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeletableRowTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val deleted = mutableListOf<Int>()
    private val opened = mutableListOf<Int>()
    private val buzzes = mutableListOf<HapticFeedbackType>()
    private var rows by mutableStateOf(listOf(1, 2))

    /** A keyed list like the history screens: deleting removes the row, undo puts it back. */
    private fun showList(opens: Boolean = false) {
        val haptics =
            object : HapticFeedback {
                override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                    buzzes += hapticFeedbackType
                }
            }
        composeTestRule.setContent {
            ZenTheme {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    LazyColumn {
                        items(rows, key = { it }) { id ->
                            DeletableRow(
                                onDelete = {
                                    deleted += id
                                    rows = rows - id
                                },
                                onClick = if (opens) ({ opened += id }) else null,
                                contentModifier = Modifier.testTag("row_$id"),
                            ) {
                                Text("Row $id", Modifier.fillMaxWidth().padding(24.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun swipedAwayThenRestored_theRowStaysAndIsNotDeletedAgain() {
        showList()
        composeTestRule.onNodeWithTag("row_1").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        assertThat(rows).containsExactly(2)

        composeTestRule.runOnIdle { rows = listOf(1, 2) }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("row_1").assertIsDisplayed()
        assertThat(deleted).containsExactly(1)
    }

    @Test
    fun talkBack_findsDeleteOnTheFocusedRow_whenTheRowDoesNotOpen() {
        showList(opens = false)

        invokeDeleteOnRow(2)

        assertThat(deleted).containsExactly(2)
    }

    @Test
    fun talkBack_findsDeleteOnTheFocusedRow_whenTheRowOpens() {
        showList(opens = true)

        invokeDeleteOnRow(2)

        assertThat(deleted).containsExactly(2)
    }

    @Test
    fun longPressLabel_namesTheOptionsMenuItOpens() {
        showList(opens = true)

        val label = composeTestRule.onNodeWithTag("row_1").fetchSemanticsNode().config[SemanticsActions.OnLongClick].label

        assertThat(label).isEqualTo("Row options")
    }

    @Test
    fun longPress_onARowThatDoesNotOpen_buzzesAndShowsTheMenu() {
        showList(opens = false)

        composeTestRule.onNodeWithTag("row_1").performTouchInput { longClick() }

        composeTestRule.onNodeWithTag("deletable_row_menu_delete").assertIsDisplayed()
        assertThat(buzzes).containsExactly(HapticFeedbackType.LongPress)
    }

    @Test
    fun deleteBackground_isDrawnOnlyWhileTheRowIsSwipedLeft() {
        rows = listOf(1)
        showList()
        composeTestRule.onNodeWithTag("deletable_row_background", useUnmergedTree = true).assertDoesNotExist()

        composeTestRule.onNodeWithTag("row_1").performTouchInput {
            down(center)
            moveBy(Offset(-width / 4f, 0f))
            moveBy(Offset(-10f, 0f))
        }

        composeTestRule.onNodeWithTag("deletable_row_background", useUnmergedTree = true).assertIsDisplayed()
    }

    /** The row's own node, the one TalkBack focuses, must carry both its text and the Delete action. */
    private fun invokeDeleteOnRow(id: Int) {
        val row = composeTestRule.onNodeWithTag("row_$id")
        row.assert(hasText("Row $id"))
        row.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        val actions = row.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        composeTestRule.runOnIdle { actions.first { it.label == "Delete" }.action() }
    }
}
