package dev.zen.feature.sequences.ui.editor

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EditHistoryTest {
    private val history = EditHistory<String>(limit = 3, coalesceWindowMs = 1_000L)

    @Test
    fun empty_hasNothingToUndo() {
        assertThat(history.canUndo).isFalse()
        assertThat(history.undo()).isNull()
    }

    @Test
    fun undo_returnsEarlierStatesNewestFirst() {
        history.record(before = "a", group = null, nowMs = 0L)
        history.record(before = "b", group = null, nowMs = 10L)

        assertThat(history.canUndo).isTrue()
        assertThat(history.undo()).isEqualTo("b")
        assertThat(history.undo()).isEqualTo("a")
        assertThat(history.canUndo).isFalse()
    }

    @Test
    fun sameGroupInQuickSuccession_isOneStep_backToTheStateBeforeTheBurst() {
        // Typing "Om" into a name: three edits, each well inside the window of the previous one.
        history.record(before = "", group = "name", nowMs = 0L)
        history.record(before = "O", group = "name", nowMs = 600L)
        history.record(before = "Om", group = "name", nowMs = 1_400L)

        assertThat(history.undo()).isEqualTo("")
        assertThat(history.canUndo).isFalse()
    }

    @Test
    fun sameGroupAfterAPause_isASeparateStep() {
        history.record(before = "", group = "name", nowMs = 0L)
        history.record(before = "Om", group = "name", nowMs = 2_500L)

        assertThat(history.undo()).isEqualTo("Om")
        assertThat(history.undo()).isEqualTo("")
    }

    @Test
    fun ungroupedEdits_neverMerge_andADifferentGroupBreaksABurst() {
        history.record(before = "a", group = null, nowMs = 0L)
        history.record(before = "b", group = null, nowMs = 1L)
        history.record(before = "c", group = "name", nowMs = 2L)
        history.record(before = "d", group = "wave", nowMs = 3L)

        assertThat(history.undo()).isEqualTo("d")
        assertThat(history.undo()).isEqualTo("c")
        assertThat(history.undo()).isEqualTo("b")
    }

    @Test
    fun anEditAfterUndo_startsANewStep_evenInTheSameGroup() {
        history.record(before = "a", group = "name", nowMs = 0L)
        history.record(before = "b", group = "name", nowMs = 100L)
        assertThat(history.undo()).isEqualTo("a")

        history.record(before = "a", group = "name", nowMs = 200L)
        assertThat(history.undo()).isEqualTo("a")
        assertThat(history.canUndo).isFalse()
    }

    @Test
    fun keepsOnlyTheNewestSteps() {
        listOf("a", "b", "c", "d").forEachIndexed { i, s -> history.record(before = s, group = null, nowMs = i.toLong()) }

        assertThat(generateSequence { history.undo() }.toList()).containsExactly("d", "c", "b").inOrder()
    }

    // A drag that pauses on its way across several slots is still one move.
    @Test
    fun aBurstOpenedUntilBroken_ignoresTheWindow_untilItIsBroken() {
        history.record(before = "abc", group = "drag:a", nowMs = 0L, untilBroken = true)
        history.record(before = "bac", group = "drag:a", nowMs = 5_000L, untilBroken = true)
        history.breakBurst()
        history.record(before = "bca", group = "drag:a", nowMs = 5_100L, untilBroken = true)

        assertThat(history.undo()).isEqualTo("bca")
        assertThat(history.undo()).isEqualTo("abc")
    }

    @Test
    fun nextSubject_namesWhatTheNextUndoChanges() {
        assertThat(history.nextSubject).isNull()
        history.record(before = "a", group = null, nowMs = 0L, subject = "stage-1")
        history.record(before = "b", group = null, nowMs = 1L, subject = null)
        assertThat(history.nextSubject).isNull()
        history.undo()
        assertThat(history.nextSubject).isEqualTo("stage-1")
    }
}
