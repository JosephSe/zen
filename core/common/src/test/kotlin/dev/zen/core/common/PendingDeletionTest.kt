package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PendingDeletionTest {
    private val committed = mutableListOf<Long>()

    private fun TestScope.deletion() = PendingDeletion(backgroundScope) { committed += it }

    @Test
    fun request_hidesAndHoldsTheCommit() = runTest {
        val deletion = deletion()

        deletion.request(7L)
        runCurrent()

        assertThat(deletion.hiddenIds.value).containsExactly(7L)
        assertThat(deletion.pendingId.value).isEqualTo(7L)
        assertThat(committed).isEmpty()
    }

    @Test
    fun undo_restoresWithoutCommitting() = runTest {
        val deletion = deletion()
        deletion.request(7L)

        deletion.undo(7L)
        deletion.commitPending()
        runCurrent()

        assertThat(deletion.hiddenIds.value).isEmpty()
        assertThat(deletion.pendingId.value).isNull()
        assertThat(committed).isEmpty()
    }

    @Test
    fun commitPending_commitsOnceAndKeepsItHidden() = runTest {
        val deletion = deletion()
        deletion.request(7L)

        deletion.commitPending()
        deletion.commitPending()
        deletion.undo(7L)
        runCurrent()

        assertThat(committed).containsExactly(7L)
        // Room re-emits after the delete; until then the row must not flash back.
        assertThat(deletion.hiddenIds.value).containsExactly(7L)
        assertThat(deletion.pendingId.value).isNull()
    }

    @Test
    fun secondRequest_commitsTheFirst() = runTest {
        val deletion = deletion()
        deletion.request(7L)

        deletion.request(9L)
        runCurrent()

        assertThat(committed).containsExactly(7L)
        assertThat(deletion.hiddenIds.value).containsExactly(7L, 9L)
        assertThat(deletion.pendingId.value).isEqualTo(9L)

        deletion.undo(9L)
        assertThat(deletion.hiddenIds.value).containsExactly(7L)
    }

    @Test
    fun undoAndCommit_forARowThatIsNoLongerPending_doNothing() = runTest {
        val deletion = deletion()
        deletion.request(7L)
        deletion.request(9L)

        // Late results from the first row's snackbar.
        deletion.undo(7L)
        deletion.commitPending(7L)
        runCurrent()

        assertThat(committed).containsExactly(7L)
        assertThat(deletion.pendingId.value).isEqualTo(9L)
        assertThat(deletion.hiddenIds.value).containsExactly(7L, 9L)
    }

    @Test
    fun commitPending_forThePendingRow_commitsIt() = runTest {
        val deletion = deletion()
        deletion.request(7L)

        deletion.commitPending(7L)
        runCurrent()

        assertThat(committed).containsExactly(7L)
        assertThat(deletion.pendingId.value).isNull()
    }

    @Test
    fun commitPending_withNothingPending_doesNothing() = runTest {
        val deletion = deletion()

        deletion.commitPending()
        runCurrent()

        assertThat(committed).isEmpty()
        assertThat(deletion.hiddenIds.value).isEmpty()
    }
}
