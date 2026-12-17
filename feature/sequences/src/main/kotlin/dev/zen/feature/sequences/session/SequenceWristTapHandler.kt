package dev.zen.feature.sequences.session

import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeInputKind
import dev.zen.core.common.PracticeInputSource
import dev.zen.core.wrist.WristHandshakeAck
import dev.zen.core.wrist.WristPracticeInput
import dev.zen.core.wrist.WristPracticeReceipt
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristTapHandler
import dev.zen.core.wrist.WristTapResult
import dev.zen.feature.sequences.domain.InputAuthority
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.TapFeedback
import dev.zen.feature.sequences.domain.authority
import javax.inject.Inject

/**
 * A watch-screen tap during a sit is a Kriya mala bead (plan 0003 §5.3, updated for plan 0004 U3.3):
 * routes both v1 taps and v2 versioned handshake/practice-input envelopes through [SessionController].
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

    override suspend fun currentHandshake(): WristHandshakeAck? {
        controller.restoreIfNeeded()
        val active = controller.session.value ?: return null
        if (active.runtime.isFinished) return null
        val inStage = active.runtime.cursor as? RuntimeCursor.InStage
        val stageId = inStage?.let { "${it.index}:${active.runtime.plan.stages.getOrNull(it.index)?.id?.value ?: 0L}" }
        val isCount = active.runtime.authority() != InputAuthority.WAVE_AUTO && inStage != null && !active.runtime.isPaused && active.runtime.plan.stages[inStage.index].spec is StageSpec.Count
        return WristHandshakeAck(
            protocolVersion = WristProtocol.PROTOCOL_VERSION,
            accepted = true,
            reason = if (isCount) "COUNT_SIT" else "OTHER_SIT",
            practiceToken = active.token,
            stageInstanceId = stageId,
        )
    }

    override suspend fun onPracticeInput(input: WristPracticeInput): WristPracticeReceipt? {
        controller.restoreIfNeeded()
        if (controller.session.value?.runtime?.isFinished != false) return null
        val kind =
            when (input.kind) {
                PracticeInputKind.COUNT_TAP.name -> PracticeInputKind.COUNT_TAP

                else -> return WristPracticeReceipt(
                    protocolVersion = WristProtocol.PROTOCOL_VERSION,
                    practiceToken = input.practiceToken,
                    eventId = input.eventId,
                    sourceSequence = input.sourceSequence,
                    status = "IGNORED",
                    detail = "UNSUPPORTED_KIND",
                )
            }
        val receipt =
            controller.handlePracticeInput(
                PracticeInput(
                    protocolVersion = input.protocolVersion,
                    practiceToken = input.practiceToken,
                    stageInstanceId = input.stageInstanceId,
                    eventId = input.eventId,
                    inputKind = kind,
                    source = PracticeInputSource.WRIST,
                    sourceSequence = input.sourceSequence,
                    sourceBootId = input.sourceBootId,
                    ageMs = input.ageMs,
                ),
            )
        return WristPracticeReceipt(
            protocolVersion = receipt.protocolVersion,
            practiceToken = receipt.practiceToken,
            eventId = receipt.eventId,
            sourceSequence = receipt.sourceSequence,
            status = receipt.status.name,
            detail = receipt.detail,
            timingUncertain = receipt.timingUncertain,
        )
    }
}
