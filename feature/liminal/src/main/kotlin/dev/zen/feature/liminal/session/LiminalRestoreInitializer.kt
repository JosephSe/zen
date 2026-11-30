package dev.zen.feature.liminal.session

import dev.zen.core.common.AppInitializer
import javax.inject.Inject

/** Restores an in-flight night after process death on every cold start. */
class LiminalRestoreInitializer
@Inject
constructor(
    private val controller: LiminalController,
) : AppInitializer {
    override suspend fun initialize() {
        controller.restoreIfNeeded()
    }
}
