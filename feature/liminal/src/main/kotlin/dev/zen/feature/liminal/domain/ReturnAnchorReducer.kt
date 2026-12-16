package dev.zen.feature.liminal.domain

import dev.zen.core.wrist.QuietMotion
import kotlinx.serialization.Serializable

@Serializable
data class ReturnAnchorPolicy(
    val observe: Boolean = false,
    val fallbackToPreset: Boolean = false,
    val nod: Boolean = false,
    val witness: Boolean = false,
    val useWrist: Boolean = false,
)

enum class ReturnAction { BEGIN, RECORD, MANUAL_TIMER, PRESET, REVEAL, INPUT }

enum class EvidenceQuality { UNKNOWN, TOUCH_ONLY, MOTION_QUIET, MOTION_WITH_HR }

enum class AnchorDecision { WAITING, OBSERVING, QUIET, MANUAL, PRESET, PRESET_FALLBACK, NO_REBOUND }

@Serializable
data class QuietEvidence(val start: Long, val end: Long, val wrist: Boolean, val settling: Boolean)

@Serializable
data class ReturnAnchor(
    val bridgeEnd: Long,
    val deadline: Long = bridgeEnd + 900_000L,
    val lastInput: Long? = null,
    val automaticStart: Boolean = false,
    val decision: AnchorDecision = AnchorDecision.WAITING,
    val evidence: QuietEvidence? = null,
    val chosen: Long? = null,
    val spentMs: Long = 0,
    val blockStart: Long? = null,
    val revision: Int = 0,
    val algorithmVersion: Int = 1,
) {
    val quality get() = when {
        evidence?.settling == true -> EvidenceQuality.MOTION_WITH_HR
        evidence != null -> EvidenceQuality.MOTION_QUIET
        lastInput != null -> EvidenceQuality.TOUCH_ONLY
        else -> EvidenceQuality.UNKNOWN
    }
}

/** All times are elapsed milliseconds. Only the upper evidence endpoint may anchor an observed schedule. */
object ReturnAnchorReducer {
    fun reserve(state: ReturnAnchor, now: Long): ReturnAnchor {
        if (state.decision != AnchorDecision.OBSERVING || state.blockStart != null ||
            state.spentMs >= 2 * QuietMotion.BLOCK || now + QuietMotion.BLOCK > state.deadline ||
            now < (state.lastInput ?: state.bridgeEnd)
        ) {
            return state
        }
        return state.copy(spentMs = state.spentMs + QuietMotion.BLOCK, blockStart = now, revision = state.revision + 1)
    }

    fun complete(state: ReturnAnchor, evidence: QuietEvidence?): ReturnAnchor {
        val start = state.blockStart ?: return state
        val released = state.copy(blockStart = null)
        if (evidence == null || evidence.start < start + QuietMotion.WARMUP ||
            evidence.end - evidence.start < 120_000 || evidence.end > minOf(start + QuietMotion.BLOCK, state.deadline)
        ) {
            return released
        }
        return released.copy(evidence = evidence, chosen = evidence.end, decision = AnchorDecision.QUIET)
    }

    fun fallback(state: ReturnAnchor, preset: Boolean) = state.copy(
        decision = if (preset) AnchorDecision.PRESET_FALLBACK else AnchorDecision.NO_REBOUND,
        chosen = if (preset) state.bridgeEnd else null,
        evidence = null,
        blockStart = null,
    )

    fun input(state: ReturnAnchor, now: Long, action: ReturnAction, policy: ReturnAnchorPolicy): ReturnAnchor {
        val reset = state.copy(lastInput = now, automaticStart = false, blockStart = null, chosen = null, evidence = null, revision = state.revision + 1)
        if (now >= state.deadline) return fallback(reset, policy.fallbackToPreset)
        return when (action) {
            ReturnAction.PRESET -> reset.copy(decision = AnchorDecision.PRESET, chosen = state.bridgeEnd)
            ReturnAction.MANUAL_TIMER -> reset.copy(decision = AnchorDecision.MANUAL, chosen = now)
            ReturnAction.REVEAL, ReturnAction.INPUT -> reset.copy(decision = if (now < state.bridgeEnd && state.decision == AnchorDecision.WAITING) AnchorDecision.WAITING else AnchorDecision.OBSERVING)
            ReturnAction.RECORD, ReturnAction.BEGIN -> reset.copy(decision = AnchorDecision.OBSERVING)
        }
    }
}
