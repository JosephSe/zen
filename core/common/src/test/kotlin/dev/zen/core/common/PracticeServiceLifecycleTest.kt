package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PracticeServiceLifecycleTest {
    private data class Practice(val name: String, val finished: Boolean = false)

    private val practice = MutableStateFlow<Practice?>(null)
    private val refreshes = MutableSharedFlow<Unit>()

    /** What a snapshot on disk would bring back after the process was killed. */
    private var saved: Practice? = null

    private val shown = mutableListOf<String>()
    private val woundDown = mutableListOf<String>()
    private var stops = 0

    /** Runs on an unconfined dispatcher, as the services run on `Dispatchers.Main.immediate`. */
    private fun TestScope.lifecycle() = PracticeServiceLifecycle(
        scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
        practice = practice,
        // Like the controllers: nothing to read when a practice is already loaded.
        restore = {
            if (practice.value == null) {
                delay(RESTORE_MS)
                if (practice.value == null) practice.value = saved
            }
        },
        isFinished = { it.finished },
        show = { shown += it.name },
        windDown = {
            delay(BELL_MS)
            woundDown += it.name
        },
        stop = { stops++ },
    )

    @Test
    fun aFinishedPractice_windsDownBeforeTheServiceStops() = runTest {
        practice.value = Practice("A")
        val lifecycle = lifecycle()
        lifecycle.observe(refreshes)

        practice.value = Practice("A", finished = true)
        advanceTimeBy(BELL_MS - 1)
        assertThat(stops).isEqualTo(0)
        advanceTimeBy(2)

        assertThat(woundDown).containsExactly("A")
        assertThat(stops).isEqualTo(1)
    }

    @Test
    fun aPracticeStartedDuringWindDown_isShownAndKeepsTheService() = runTest {
        practice.value = Practice("A", finished = true)
        lifecycle().observe(refreshes)
        advanceTimeBy(BELL_MS / 2)

        practice.value = Practice("B")
        advanceTimeBy(BELL_MS * 2)

        assertThat(shown).containsExactly("B")
        assertThat(woundDown).isEmpty()
        assertThat(stops).isEqualTo(0)
    }

    @Test
    fun theSecondPractice_windsDownInItsTurn() = runTest {
        practice.value = Practice("A", finished = true)
        lifecycle().observe(refreshes)
        advanceTimeBy(BELL_MS / 2)
        practice.value = Practice("B")

        practice.value = Practice("B", finished = true)
        advanceTimeBy(BELL_MS + 1)

        assertThat(woundDown).containsExactly("B")
        assertThat(stops).isEqualTo(1)
    }

    // #64: B started and finished between two collections, so only its finished state was ever seen.
    @Test
    fun aPracticeFinishedUnseenDuringAWindDown_getsAWindDownOfItsOwn() = runTest {
        practice.value = Practice("A", finished = true)
        lifecycle().observe(refreshes)
        advanceTimeBy(BELL_MS / 2)

        practice.value = Practice("B", finished = true)
        advanceTimeBy(BELL_MS / 2 + 1)
        assertThat(stops).isEqualTo(0)
        advanceTimeBy(BELL_MS / 2)

        assertThat(woundDown).containsExactly("B")
        assertThat(stops).isEqualTo(1)
    }

    @Test
    fun dismissingOrRefreshingTheFinishedPractice_doesNotCutTheWindDownShortOrRepeatIt() = runTest {
        practice.value = Practice("A", finished = true)
        lifecycle().observe(refreshes)
        advanceTimeBy(BELL_MS / 2)

        refreshes.emit(Unit)
        practice.value = null
        advanceTimeBy(1)
        assertThat(stops).isEqualTo(0)
        advanceTimeBy(BELL_MS)
        refreshes.emit(Unit)
        advanceTimeBy(BELL_MS * 2)

        assertThat(woundDown).containsExactly("A")
        assertThat(stops).isEqualTo(1)
    }

    @Test
    fun coldStart_restoresBeforeDecidingThereIsNothingToDo() = runTest {
        saved = Practice("A")
        val lifecycle = lifecycle()

        lifecycle.observe(refreshes)
        lifecycle.onStartCommand(null)
        advanceTimeBy(RESTORE_MS * 3)

        assertThat(shown).contains("A")
        assertThat(stops).isEqualTo(0)
    }

    @Test
    fun coldStart_appliesTheCommandToTheRestoredPractice() = runTest {
        saved = Practice("A")
        val lifecycle = lifecycle()

        lifecycle.observe(refreshes)
        lifecycle.onStartCommand { practice.value = practice.value?.copy(finished = true) }
        advanceTimeBy(RESTORE_MS * 3 + BELL_MS)

        assertThat(woundDown).containsExactly("A")
        assertThat(stops).isEqualTo(1)
    }

    @Test
    fun coldStart_withNothingSaved_stops() = runTest {
        val lifecycle = lifecycle()

        lifecycle.observe(refreshes)
        lifecycle.onStartCommand(null)
        advanceTimeBy(RESTORE_MS * 3)

        assertThat(stops).isAtLeast(1)
        assertThat(shown).isEmpty()
    }

    private companion object {
        const val RESTORE_MS = 50L
        const val BELL_MS = 10_000L
    }
}
