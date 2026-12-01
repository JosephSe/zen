package dev.zen.feature.sequences.session

import dev.zen.core.wrist.WristTapHandler
import dev.zen.core.wrist.WristTapResult
import dev.zen.feature.sequences.domain.TapFeedback
import javax.inject.Inject

/**
 * A watch-screen tap during a sit is a Kriya mala bead (plan 0003 §5.3): the same Count-stage tap
 * as the screen or Volume Down. Outside a Count stage it is not counted, and the watch is told so.
 */
class SequenceWristTapHandler
@Inject
constructor(
    private val controller: SessionController,
) : WristTapHandler {
    override suspend fun onWristTap(): WristTapResult? {
        // The tap may be what started this process; the sit it belongs to is still on disk.
        controller.restoreIfNeeded()
        if (controller.session.value?.runtime?.isFinished != false) return null
        return when (controller.recordCountTap(feelOnPhone = false)) {
            TapFeedback.Bead -> WristTapResult.BEAD
            TapFeedback.Milestone -> WristTapResult.MILESTONE
            TapFeedback.StageComplete -> WristTapResult.STAGE_COMPLETE
            null -> if (controller.session.value?.runtime?.isFinished == false) WristTapResult.NOT_COUNTED else WristTapResult.IGNORED
        }
    }
}
