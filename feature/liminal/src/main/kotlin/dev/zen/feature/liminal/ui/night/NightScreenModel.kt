package dev.zen.feature.liminal.ui.night

import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.NightRuntime

/** What the conditioning and night screens show; a pure projection of the runtime at `now`. */
data class NightScreenModel(
    val phase: NightPhase,
    val mode: LiminalMode,
    /** Time left until lights-out while conditioning; `0` otherwise. */
    val conditioningRemainingMs: Long,
    /** `0..1` through the 3-min conditioning. */
    val conditioningProgress: Float,
    val conditioningPulsesPlayed: Int,
    val conditioningPulseCount: Int,
    val bookmarks: Int,
    /** Wall time of the next Ghost Chime or wake bowl. */
    val nextCueWall: Long?,
    /** A 2-finger hold records a voice memo (plan 0003 §3). */
    val voiceRecall: Boolean = false,
    /** A voice memo is recording right now. */
    val recordingMemo: Boolean = false,
    val returnOptions: Boolean = false,
    val witness: Boolean = false,
    val hasAnchor: Boolean = false,
    val glyphs: Boolean = false,
    val captureFailed: Boolean = false,
    val quiet: Boolean = false,
    val quietFailed: Boolean = false,
    val captureOnly: Boolean = false,
) {
    val isFinished: Boolean get() = phase == NightPhase.FINISHED

    companion object {
        fun from(runtime: NightRuntime, nowElapsed: Long, recordingMemo: Boolean = false): NightScreenModel {
            val conditioning = runtime.phase == NightPhase.CONDITIONING
            val remaining = if (conditioning) (runtime.sleepStartElapsed - nowElapsed).coerceIn(0L, LiminalTimeline.CONDITIONING_MS) else 0L
            val next = runtime.pendingCues.firstOrNull { it.kind == CueKind.GHOST || it.kind == CueKind.WAKE }
            return NightScreenModel(
                phase = runtime.phase,
                hasAnchor = runtime.anchor != null,
                glyphs = runtime.config.glyphs,
                captureFailed = runtime.captureFailed,
                quiet = runtime.outputs.quiet,
                quietFailed = runtime.quietFailed, captureOnly = runtime.config.contract.captureOnly,
                returnOptions = runtime.anchor != null && runtime.phase in setOf(NightPhase.WBTB_BRIDGE, NightPhase.OBSERVING_RETURN),
                witness = runtime.config.returnPolicy.witness,
                mode = runtime.config.mode,
                conditioningRemainingMs = remaining,
                conditioningProgress = if (conditioning) 1f - remaining.toFloat() / LiminalTimeline.CONDITIONING_MS else 1f,
                conditioningPulsesPlayed = runtime.count(NightEventKind.CONDITIONING_PULSE),
                conditioningPulseCount = LiminalTimeline.CONDITIONING_OFFSETS_MS.size,
                bookmarks = runtime.count(NightEventKind.USER_BOOKMARK),
                nextCueWall = next?.atElapsed?.takeIf { !runtime.outputs.quiet && it >= runtime.outputs.protectedUntil && it < runtime.outputs.cutoffElapsed }?.let(runtime::wallTimeOf),
                voiceRecall = runtime.config.voiceRecall,
                recordingMemo = recordingMemo && !runtime.isFinished,
            )
        }
    }
}
