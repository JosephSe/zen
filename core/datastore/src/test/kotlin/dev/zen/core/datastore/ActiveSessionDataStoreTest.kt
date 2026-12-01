package dev.zen.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.ActivePracticeType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveSessionDataStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val emptyLiminal =
        object : ActiveLiminalDataStore {
            override val snapshot = flowOf<ActiveLiminalSnapshot?>(null)

            override suspend fun get(): ActiveLiminalSnapshot? = null

            override suspend fun save(snapshot: ActiveLiminalSnapshot) = Unit

            override suspend fun clear() = Unit
        }

    @Test
    fun snapshot_persistsAllFieldsIncludingBootCountAndClearsToNull() = runTest {
        val file = tempFolder.newFile("active_session.preferences_pb")
        val ds =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { file },
            )
        val store = ActiveSessionDataStoreImpl(ds)

        store.snapshot.test {
            assertThat(awaitItem()).isNull()

            val sample =
                ActiveSessionSnapshot(
                    token = "tok-123",
                    sequenceId = 42L,
                    sequenceName = "Kriya Sadhana",
                    bootCount = 7,
                    savedAtWallMs = 1_700_000_000_000L,
                    plannedEndWallMs = 1_700_001_200_000L,
                    payloadJson = """{"cursor":"InStage","index":1}""",
                )
            store.save(sample)
            assertThat(awaitItem()).isEqualTo(sample)

            store.clear()
            assertThat(awaitItem()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun activePracticeCoordinator_enforcesMutualExclusionAndInitializesFromPersistedSnapshot() {
        val file = tempFolder.newFile("active_session_coord.preferences_pb")

        runTest {
            val ds1 =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { file },
                )
            val store1 = ActiveSessionDataStoreImpl(ds1)
            val coordinator1 = ActivePracticeCoordinatorImpl(store1, emptyLiminal, backgroundScope)
            runCurrent()

            assertThat(coordinator1.activePractice.value).isEqualTo(ActivePracticeType.NONE)
            assertThat(coordinator1.tryAcquire(ActivePracticeType.NONE)).isFalse()
            assertThat(coordinator1.tryAcquire(ActivePracticeType.SEQUENCE)).isTrue()
            assertThat(coordinator1.activePractice.value).isEqualTo(ActivePracticeType.SEQUENCE)
            assertThat(coordinator1.tryAcquire(ActivePracticeType.LIMINAL)).isFalse()

            // Releasing a different type must not release SEQUENCE
            coordinator1.release(ActivePracticeType.LIMINAL)
            assertThat(coordinator1.activePractice.value).isEqualTo(ActivePracticeType.SEQUENCE)

            store1.save(
                ActiveSessionSnapshot(
                    token = "tok-abc",
                    sequenceId = 1L,
                    sequenceName = "Classic Sit",
                    bootCount = 3,
                    savedAtWallMs = 1000L,
                    plannedEndWallMs = null,
                    payloadJson = "{}",
                ),
            )
            runCurrent()
        }

        // Fresh coordinator sees persisted snapshot on startup and blocks LIMINAL
        runTest {
            val ds2 =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { file },
                )
            val store2 = ActiveSessionDataStoreImpl(ds2)
            val coordinator2 = ActivePracticeCoordinatorImpl(store2, emptyLiminal, backgroundScope)
            runCurrent()

            assertThat(coordinator2.activePractice.value).isEqualTo(ActivePracticeType.SEQUENCE)
            assertThat(coordinator2.tryAcquire(ActivePracticeType.LIMINAL)).isFalse()

            // As the controller does when the sit ends.
            store2.clear()
            coordinator2.release(ActivePracticeType.SEQUENCE)
            assertThat(coordinator2.activePractice.value).isEqualTo(ActivePracticeType.NONE)
            assertThat(coordinator2.tryAcquire(ActivePracticeType.LIMINAL)).isTrue()
            assertThat(coordinator2.activePractice.value).isEqualTo(ActivePracticeType.LIMINAL)
        }
    }
}
