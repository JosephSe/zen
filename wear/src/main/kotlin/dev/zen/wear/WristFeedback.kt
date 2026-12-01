package dev.zen.wear

import dev.zen.core.wrist.WristTapResult

/** One primitive or fallback pulse of a wrist vibration. */
data class WristPulse(
    /** `0..1` strength for `VibrationEffect.Composition`. */
    val scale: Float,
    /** Fallback one-shot length when primitives are unsupported. */
    val fallbackMs: Long,
    /** Gap before this pulse. */
    val delayMs: Int = 0,
)

/** Pure vibration vocabulary on the watch (plan 0003 §5.2, §5.3). */
object WristFeedback {
    /**
     * Ghost Tap: a feather-light low tick that grows a little with each pulse of the ladder, like
     * the chime's dB micro-escalation (pulse 0 → 0.3, 1 → 0.45, 2 → 0.6).
     */
    fun ghostTap(pulseIndex: Int): List<WristPulse> = listOf(WristPulse(scale = 0.3f + 0.15f * pulseIndex.coerceIn(0, 2), fallbackMs = GHOST_TAP_MS))

    /** Answer to a screen tap: one tick for a bookmark or bead, two for a milestone, none when the phone did not take it. */
    fun tapAnswer(result: WristTapResult): List<WristPulse> = when (result) {
        WristTapResult.BOOKMARKED, WristTapResult.BEAD -> listOf(TICK)
        WristTapResult.MILESTONE, WristTapResult.WAKE_ACKNOWLEDGED, WristTapResult.STAGE_COMPLETE -> listOf(TICK, TICK.copy(delayMs = DOUBLE_GAP_MS))
        WristTapResult.CONDITIONING, WristTapResult.NOT_COUNTED, WristTapResult.IGNORED -> emptyList()
    }

    /** Dim on-screen word for the last tap; `null` keeps the screen empty. */
    fun label(result: WristTapResult?): String? = when (result) {
        WristTapResult.BOOKMARKED -> "Bookmarked"
        WristTapResult.WAKE_ACKNOWLEDGED -> "Awake"
        WristTapResult.BEAD, WristTapResult.MILESTONE -> "Bead"
        WristTapResult.STAGE_COMPLETE -> "Stage complete"
        WristTapResult.CONDITIONING -> "Conditioning, not bookmarked"
        WristTapResult.NOT_COUNTED -> "Not counted now"
        WristTapResult.IGNORED -> "Nothing running on the phone"
        null -> null
    }

    const val GHOST_TAP_MS = 60L
    private const val DOUBLE_GAP_MS = 120
    private val TICK = WristPulse(scale = 0.5f, fallbackMs = 25L)
}
