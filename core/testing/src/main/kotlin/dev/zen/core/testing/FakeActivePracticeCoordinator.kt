package dev.zen.core.testing

import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FakeActivePracticeCoordinator(
    initial: ActivePracticeType = ActivePracticeType.NONE,
) : ActivePracticeCoordinator {
    private val mutex = Mutex()
    private val state = MutableStateFlow(initial)
    override val activePractice: StateFlow<ActivePracticeType> = state.asStateFlow()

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

    fun setActive(type: ActivePracticeType) {
        state.value = type
    }
}
