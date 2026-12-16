package dev.zen.feature.liminal.session

import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeInputKind
import dev.zen.core.common.PracticeInputSource
import dev.zen.core.wrist.WristHandshakeAck
import dev.zen.core.wrist.WristPracticeInput
import dev.zen.core.wrist.WristPracticeReceipt
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristTapHandler
import dev.zen.core.wrist.WristTapResult
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.NightTapKind
import javax.inject.Inject

/** A watch-screen tap during a night is the same blind tap as on the phone (plan 0003 §5.3, plan 0004 U3.3). */
class LiminalWristTapHandler
@Inject
constructor(
    private val controller: LiminalController,
) : WristTapHandler {
    override suspend fun onWristTap(): WristTapResult? {
        // The tap may be what started this process; the night it belongs to is still on disk.
        controller.restoreIfNeeded()
        if (controller.night.value?.runtime?.isFinished != false) return null
        return when (controller.tap(feelOnPhone = false)) {
            NightTapKind.BOOKMARKED -> WristTapResult.BOOKMARKED

            NightTapKind.WAKE_ACKNOWLEDGED -> WristTapResult.WAKE_ACKNOWLEDGED

            // The night is running, so a refused tap means conditioning: the watch must not claim the phone is idle.
            NightTapKind.IGNORED ->
                if (controller.night.value?.runtime?.phase == NightPhase.CONDITIONING) WristTapResult.CONDITIONING else WristTapResult.IGNORED
        }
    }

    override suspend fun currentHandshake(): WristHandshakeAck? {
        controller.restoreIfNeeded()
        val active = controller.night.value ?: return null
        if (active.runtime.isFinished) return null
        return WristHandshakeAck(
            protocolVersion = WristProtocol.PROTOCOL_VERSION,
            accepted = true,
            reason = if (active.runtime.config.glyphs && active.runtime.phase !in setOf(NightPhase.CONDITIONING, NightPhase.WBTB_WAKE)) "SILENT_GLYPHS" else active.runtime.phase.name,
            practiceToken = active.token,
            stageInstanceId = active.runtime.phase.name,
        )
    }

    override suspend fun onPracticeInput(input: WristPracticeInput): WristPracticeReceipt? {
        controller.restoreIfNeeded()
        if (controller.night.value?.runtime?.isFinished != false) return null
        val kind =
            when (input.kind) {
                PracticeInputKind.NIGHT_BOOKMARK.name -> PracticeInputKind.NIGHT_BOOKMARK

                PracticeInputKind.NIGHT_WAKE_ACK.name -> PracticeInputKind.NIGHT_WAKE_ACK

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
                    payload = input.tag,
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
