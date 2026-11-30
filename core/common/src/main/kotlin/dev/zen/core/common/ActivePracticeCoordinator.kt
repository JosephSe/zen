package dev.zen.core.common

import kotlinx.coroutines.flow.StateFlow

enum class ActivePracticeType {
    NONE,
    SEQUENCE,
    LIMINAL,
}

interface ActivePracticeCoordinator {
    val activePractice: StateFlow<ActivePracticeType>

    suspend fun tryAcquire(type: ActivePracticeType): Boolean

    suspend fun release(type: ActivePracticeType)
}
