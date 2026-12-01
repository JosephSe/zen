package dev.zen.feature.liminal.session

import dev.zen.core.wrist.WristTapHandler
import dev.zen.core.wrist.WristTapResult
import dev.zen.feature.liminal.domain.NightTapKind
import javax.inject.Inject

/** A watch-screen tap during a night is the same blind tap as on the phone (plan 0003 §5.3). */
class LiminalWristTapHandler
@Inject
constructor(
    private val controller: LiminalController,
) : WristTapHandler {
    override suspend fun onWristTap(): WristTapResult? {
        // The tap may be what started this process; the night it belongs to is still on disk.
        controller.restoreIfNeeded()
        if (controller.night.value?.runtime?.isFinished != false) return null
        return when (controller.tap()) {
            NightTapKind.BOOKMARKED -> WristTapResult.BOOKMARKED
            NightTapKind.WAKE_ACKNOWLEDGED -> WristTapResult.WAKE_ACKNOWLEDGED
            NightTapKind.IGNORED -> WristTapResult.IGNORED
        }
    }
}
