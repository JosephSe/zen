package dev.zen.core.datastore

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.ActivePracticeType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ActivePracticeCoordinatorImplTest {
    private class Sits(
        override val snapshot: Flow<ActiveSessionSnapshot?>,
    ) : ActiveSessionDataStore {
        override suspend fun get() = snapshot.first()

        override suspend fun save(snapshot: ActiveSessionSnapshot) = Unit

        override suspend fun clear() = Unit
    }

    private class Nights(
        override val snapshot: Flow<ActiveLiminalSnapshot?>,
    ) : ActiveLiminalDataStore {
        override suspend fun get() = snapshot.first()

        override suspend fun save(snapshot: ActiveLiminalSnapshot) = Unit

        override suspend fun clear() = Unit
    }

    private fun sit(savedAt: Long = 1_000L) = ActiveSessionSnapshot(
        token = "sit",
        sequenceId = 1L,
        sequenceName = "Classic Sit",
        bootCount = 3,
        savedAtWallMs = savedAt,
        plannedEndWallMs = null,
        payloadJson = "{}",
    )

    private fun night(savedAt: Long = 1_000L) = ActiveLiminalSnapshot(
        token = "night",
        bootCount = 3,
        savedAtWallMs = savedAt,
        plannedEndWallMs = null,
        payloadJson = "{}",
    )

    @Test
    fun anAcquisitionMadeBeforeTheSnapshotsAreRead_waitsForThem() = runTest {
        val disk = CompletableDeferred<ActiveSessionSnapshot?>()
        val coordinator = ActivePracticeCoordinatorImpl(Sits(flow { emit(disk.await()) }), Nights(MutableStateFlow(null)), backgroundScope)

        val night = async { coordinator.tryAcquire(ActivePracticeType.LIMINAL) }
        runCurrent()
        assertThat(night.isCompleted).isFalse()
        disk.complete(sit())

        assertThat(night.await()).isFalse()
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.SEQUENCE)
    }

    @Test
    fun aLateClearOfThePreviousSit_doesNotRevokeTheRepeatedOne() = runTest {
        val sits = MutableStateFlow<ActiveSessionSnapshot?>(sit())
        val coordinator = ActivePracticeCoordinatorImpl(Sits(sits), Nights(MutableStateFlow(null)), backgroundScope)
        runCurrent()

        // The sit ends and Repeat is tapped before the cleared snapshot has been observed.
        coordinator.release(ActivePracticeType.SEQUENCE)
        assertThat(coordinator.tryAcquire(ActivePracticeType.SEQUENCE)).isTrue()
        sits.value = null
        runCurrent()

        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.SEQUENCE)
        assertThat(coordinator.tryAcquire(ActivePracticeType.LIMINAL)).isFalse()
    }

    @Test
    fun withBothSnapshotsOnDisk_theMostRecentlySavedPracticeOwnsTheClaim() = runTest {
        val nightIsNewer =
            ActivePracticeCoordinatorImpl(Sits(MutableStateFlow(sit(1_000L))), Nights(MutableStateFlow(night(2_000L))), backgroundScope)
        val sitIsNewer =
            ActivePracticeCoordinatorImpl(Sits(MutableStateFlow(sit(2_000L))), Nights(MutableStateFlow(night(1_000L))), backgroundScope)
        runCurrent()

        assertThat(nightIsNewer.activePractice.value).isEqualTo(ActivePracticeType.LIMINAL)
        assertThat(sitIsNewer.activePractice.value).isEqualTo(ActivePracticeType.SEQUENCE)
    }
}
