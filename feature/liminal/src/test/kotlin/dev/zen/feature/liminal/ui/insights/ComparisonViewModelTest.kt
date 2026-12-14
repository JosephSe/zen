package dev.zen.feature.liminal.ui.insights

import com.google.common.truth.Truth.assertThat
import dev.zen.core.datastore.RecallDraftStore
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.data.PracticeLogRepository
import dev.zen.feature.liminal.domain.SleepStage
import dev.zen.feature.liminal.domain.SleepStageInterval
import dev.zen.feature.liminal.testing.FakeNightHistoryRepository
import dev.zen.feature.liminal.testing.FakeSleepStageSource
import dev.zen.feature.liminal.testing.NightFixtures.MIN
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ComparisonViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    @Test
    fun twoSourcesWithoutAChoiceAreNotSpliced() = runTest(mainDispatcherRule.testDispatcher) {
        val state = viewModel(preferred = emptyMap()).uiState.value
        assertThat(state.nightsNeedingSourceChoice).isEqualTo(1)
        assertThat(state.sleepRead).isTrue()
        assertThat(state.report?.rem?.inRem).isEqualTo(0)
        assertThat(state.report?.rem?.knownStage).isEqualTo(0)
    }

    @Test
    fun aChosenOriginIsUsedAndTheNightIsNotLeftUnspliced() = runTest(mainDispatcherRule.testDispatcher) {
        val state = viewModel(preferred = mapOf(8L to "com.example.a")).uiState.value
        assertThat(state.nightsNeedingSourceChoice).isEqualTo(0)
        assertThat(state.report?.rem?.inRem).isEqualTo(1)
        assertThat(state.report?.rem?.knownStage).isEqualTo(1)
    }

    @Test
    fun refreshHealthReadsSleepAgainWhenItIsAlreadyGranted() = runTest(mainDispatcherRule.testDispatcher) {
        lateinit var sleep: FakeSleepStageSource
        val vm = viewModel(emptyMap()) { sleep = it }
        assertThat(sleep.reads).hasSize(1)
        vm.refreshHealth()
        runCurrent()
        assertThat(sleep.reads).hasSize(2)
    }

    @Test
    fun refreshHealthClearsStagesWhenTheGrantIsRevoked() = runTest(mainDispatcherRule.testDispatcher) {
        lateinit var sleep: FakeSleepStageSource
        val vm = viewModel(mapOf(8L to "com.example.a")) { sleep = it }
        assertThat(vm.uiState.value.sleepRead).isTrue()
        assertThat(vm.uiState.value.report?.rem?.inRem).isEqualTo(1)
        sleep.access = HealthAccess.NOT_GRANTED
        vm.refreshHealth()
        runCurrent()
        assertThat(vm.uiState.value.sleepRead).isFalse()
        assertThat(vm.uiState.value.report?.rem).isNull()
        assertThat(sleep.reads).hasSize(1)
    }

    private fun TestScope.viewModel(
        preferred: Map<Long, String>,
        hook: (FakeSleepStageSource) -> Unit = {},
    ): ComparisonViewModel {
        val night = record(id = 8L, events = listOf(chime(30)))
        val history = FakeNightHistoryRepository(listOf(night))
        val sleep =
            FakeSleepStageSource(
                access = HealthAccess.GRANTED,
                stages =
                listOf(
                    SleepStageInterval(
                        startWall = night.startedWall,
                        endWall = night.startedWall + 60 * MIN,
                        stage = SleepStage.REM,
                        originId = "com.example.a",
                        recordId = "a1",
                        modifiedAtWall = 1L,
                    ),
                    SleepStageInterval(
                        startWall = night.startedWall,
                        endWall = night.startedWall + 60 * MIN,
                        stage = SleepStage.LIGHT,
                        originId = "com.example.b",
                        recordId = "b1",
                        modifiedAtWall = 1L,
                    ),
                ),
            )
        hook(sleep)
        val vm =
            ComparisonViewModel(
                history = history,
                practiceLog = PracticeLogRepository { flowOf(emptyList()) },
                sleep = sleep,
                drafts = OriginDrafts(preferred),
            )
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    private class OriginDrafts(initial: Map<Long, String>) : RecallDraftStore by RecallDraftStore.None {
        private val origins = MutableStateFlow(initial)

        override fun observePreferredOrigins(): Flow<Map<Long, String>> = origins

        override fun observePreferredOrigin(nightId: Long): Flow<String?> = origins.map { it[nightId] }
    }
}
