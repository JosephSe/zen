package dev.zen.feature.sequences.session

import dev.zen.core.common.AppInitializer
import javax.inject.Inject

/** Restores an in-flight sit after process death on every cold start (plan §6.2.3). */
class SessionRestoreInitializer
@Inject
constructor(
    private val controller: SessionController,
) : AppInitializer {
    override suspend fun initialize() {
        controller.restoreIfNeeded()
    }
}
