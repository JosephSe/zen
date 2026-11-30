package dev.zen.feature.liminal.ui.home

import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.testing.FakeAcousticProfileRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiminalHomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun listsProfilesAndCreatesANewOne() = runTest {
        val repo = FakeAcousticProfileRepository()
        val vm = LiminalHomeViewModel(repo)
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        assertThat(vm.uiState.value.loading).isFalse()
        assertThat(vm.uiState.value.profiles.map { it.name }).containsExactly("Next to Pillow (Quiet)")

        var opened: Long? = null
        vm.createProfile("New profile") { opened = it }
        runCurrent()

        assertThat(opened).isEqualTo(2L)
        assertThat(vm.uiState.value.profiles.map { it.name }).containsExactly("Next to Pillow (Quiet)", "New profile").inOrder()
    }
}
