package dev.zen.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.ActivePracticeType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveLiminalDataStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val noSequence =
        object : ActiveSessionDataStore {
            override val snapshot: Flow<ActiveSessionSnapshot?> = flowOf(null)

            override suspend fun get(): ActiveSessionSnapshot? = null

            override suspend fun save(snapshot: ActiveSessionSnapshot) = Unit

            override suspend fun clear() = Unit
        }

    private val sample =
        ActiveLiminalSnapshot(
            token = "night-1",
            bootCount = 9,
            savedAtWallMs = 1_700_000_000_000L,
            plannedEndWallMs = 1_700_025_000_000L,
            payloadJson = """{"v":1}""",
        )

    @Test
    fun snapshot_roundTripsEveryFieldAndClears() = runTest {
        val file = tempFolder.newFile("active_liminal.preferences_pb")
        val store = ActiveLiminalDataStoreImpl(PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file }))

        assertThat(store.get()).isNull()
        store.save(sample)
        assertThat(store.get()).isEqualTo(sample)
        store.save(sample.copy(plannedEndWallMs = null))
        assertThat(store.get()?.plannedEndWallMs).isNull()
        store.clear()
        assertThat(store.get()).isNull()
    }

    @Test
    fun coordinator_treatsAPersistedNightAsActiveUntilItIsReleased() {
        val file = tempFolder.newFile("active_liminal_coord.preferences_pb")
        runTest {
            val store = ActiveLiminalDataStoreImpl(PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file }))
            store.save(sample)
        }

        runTest {
            val store = ActiveLiminalDataStoreImpl(PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file }))
            val coordinator = ActivePracticeCoordinatorImpl(noSequence, store, backgroundScope)
            runCurrent()

            assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.LIMINAL)
            assertThat(coordinator.tryAcquire(ActivePracticeType.SEQUENCE)).isFalse()

            // As the controller does when the night ends.
            store.clear()
            coordinator.release(ActivePracticeType.LIMINAL)
            assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.NONE)
            assertThat(coordinator.tryAcquire(ActivePracticeType.SEQUENCE)).isTrue()
        }
    }
}
