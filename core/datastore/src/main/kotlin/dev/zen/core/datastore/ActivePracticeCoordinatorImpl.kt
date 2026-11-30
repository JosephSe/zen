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
    @ApplicationScope appScope: CoroutineScope,
) : ActivePracticeCoordinator {
    private val mutex = Mutex()
    private val state = MutableStateFlow(ActivePracticeType.NONE)
    private var hadSequenceSnapshot = false

    override val activePractice: StateFlow<ActivePracticeType> = state.asStateFlow()

    init {
        appScope.launch {
            activeSessionDataStore.snapshot.collect { snap ->
                mutex.withLock {
                    if (snap != null) {
                        hadSequenceSnapshot = true
                        if (state.value == ActivePracticeType.NONE) {
                            state.value = ActivePracticeType.SEQUENCE
                        }
                    } else if (hadSequenceSnapshot) {
                        hadSequenceSnapshot = false
                        if (state.value == ActivePracticeType.SEQUENCE) {
                            state.value = ActivePracticeType.NONE
                        }
                    }
                }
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
