package dev.zen.feature.liminal.ui.history

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.testing.FakeNightHistoryRepository
import dev.zen.feature.liminal.testing.NightFixtures.bookmark
import dev.zen.feature.liminal.testing.NightFixtures.record
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NightHistoryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repo = FakeNightHistoryRepository(listOf(record(id = 3L, events = listOf(bookmark(10), bookmark(20))), record(id = 2L, events = listOf(bookmark(5)))))

    private fun TestScope.started(): NightHistoryViewModel {
        val vm = NightHistoryViewModel(repo, backgroundScope)
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun delete_hidesTheNightAndItsBookmarksAtOnce_butKeepsItUntilTheSnackbarGoes() = runTest {
        val vm = started()

        vm.delete(3L)
        runCurrent()

        val state = vm.uiState.value
        assertThat(state.nights.map { it.id }).containsExactly(2L)
        assertThat(state.bookmarkCount).isEqualTo(1)
        assertThat(state.pendingDelete?.id).isEqualTo(3L)
        assertThat(repo.deletedNights).isEmpty()
    }

    @Test
    fun undoDelete_bringsTheNightBack() = runTest {
        val vm = started()
        vm.delete(3L)

        vm.undoDelete(3L)
        runCurrent()

        assertThat(vm.uiState.value.nights.map { it.id }).containsExactly(3L, 2L).inOrder()
        assertThat(repo.deletedNights).isEmpty()
    }

    @Test
    fun commitDelete_deletesTheNight() = runTest {
        val vm = started()
        vm.delete(3L)

        vm.commitDelete()
        runCurrent()

        assertThat(repo.deletedNights).containsExactly(3L)
        assertThat(vm.uiState.value.nights.map { it.id }).containsExactly(2L)
    }

    @Test
    fun aSecondDelete_commitsTheFirst_whoseSnackbarCanNoLongerTouchTheSecond() = runTest {
        val vm = started()
        vm.delete(3L)
        vm.delete(2L)
        runCurrent()
        assertThat(repo.deletedNights).containsExactly(3L)

        // Late results from the first night's snackbar.
        vm.undoDelete(3L)
        vm.commitDelete(3L)
        runCurrent()

        assertThat(repo.deletedNights).containsExactly(3L)
        assertThat(vm.uiState.value.pendingDelete?.id).isEqualTo(2L)
        assertThat(vm.uiState.value.nights).isEmpty()
    }

    @Test
    fun leavingTheScreen_withAnUndoStillOffered_deletesTheNight() = runTest {
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(store, viewModelFactory { initializer { NightHistoryViewModel(repo, backgroundScope) } })[NightHistoryViewModel::class]
        vm.delete(3L)

        store.clear()
        runCurrent()

        assertThat(repo.deletedNights).containsExactly(3L)
    }
}
