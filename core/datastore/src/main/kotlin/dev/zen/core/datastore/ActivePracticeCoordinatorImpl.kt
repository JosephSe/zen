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

    /** Practices whose persisted snapshot this coordinator has seen, so only their clearing releases them. */
    private val withSnapshot = mutableSetOf<ActivePracticeType>()

    override val activePractice: StateFlow<ActivePracticeType> = state.asStateFlow()

    init {
        // A persisted snapshot means a sit or night is in flight (restore may still be pending).
        appScope.launch { activeSessionDataStore.snapshot.collect { track(ActivePracticeType.SEQUENCE, present = it != null) } }
        appScope.launch { activeLiminalDataStore.snapshot.collect { track(ActivePracticeType.LIMINAL, present = it != null) } }
    }

    private suspend fun track(type: ActivePracticeType, present: Boolean) {
        mutex.withLock {
            if (present) {
                withSnapshot += type
                if (state.value == ActivePracticeType.NONE) state.value = type
            } else if (withSnapshot.remove(type) && state.value == type) {
                state.value = ActivePracticeType.NONE
            }
        }
    }

    override suspend fun tryAcquire(type: ActivePracticeType): Boolean = mutex.withLock {
        if (type == ActivePracticeType.NONE) return@withLock false
        val current = state.value
        if (current != ActivePracticeType.NONE && current != type) {
            return@withLock false
        }
        state.value = type
        true
    }

    override suspend fun release(type: ActivePracticeType) {
        mutex.withLock {
            if (state.value == type) {
                state.value = ActivePracticeType.NONE
            }
        }
    }
}
