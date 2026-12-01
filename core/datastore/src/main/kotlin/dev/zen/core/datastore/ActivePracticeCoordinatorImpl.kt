package dev.zen.core.datastore

import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ActivePracticeCoordinatorImpl
@Inject
constructor(
    activeSessionDataStore: ActiveSessionDataStore,
    activeLiminalDataStore: ActiveLiminalDataStore,
    @ApplicationScope appScope: CoroutineScope,
) : ActivePracticeCoordinator {
    private val mutex = Mutex()
    private val state = MutableStateFlow(ActivePracticeType.NONE)

    override val activePractice: StateFlow<ActivePracticeType> = state.asStateFlow()

    /**
     * A persisted snapshot means a sit or night is in flight (restore may still be pending), so it
     * holds the claim from the start. Disk is read this once: afterwards only [tryAcquire] and
     * [release] move the claim, so a cleared snapshot seen late cannot revoke a newer practice.
     */
    private val hydration =
        appScope.launch {
            val sit = activeSessionDataStore.get()
            val night = activeLiminalDataStore.get()
            state.value =
                when {
                    // Both on disk: the one saved last is the one that was running.
                    sit != null && (night == null || sit.savedAtWallMs >= night.savedAtWallMs) -> ActivePracticeType.SEQUENCE

                    night != null -> ActivePracticeType.LIMINAL

                    else -> ActivePracticeType.NONE
                }
        }

    override suspend fun tryAcquire(type: ActivePracticeType): Boolean {
        hydration.join()
        return mutex.withLock {
            if (type == ActivePracticeType.NONE) return@withLock false
            val current = state.value
            if (current != ActivePracticeType.NONE && current != type) {
                return@withLock false
            }
            state.value = type
            true
        }
    }

    override suspend fun release(type: ActivePracticeType) {
        hydration.join()
        mutex.withLock {
            if (state.value == type) {
                state.value = ActivePracticeType.NONE
            }
        }
    }
}
