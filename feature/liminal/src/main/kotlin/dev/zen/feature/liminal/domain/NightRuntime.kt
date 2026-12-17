package dev.zen.feature.liminal.domain

import dev.zen.core.common.ReceiptLedger

/** Where the night stands (plan 0002 §4.3). */
enum class NightPhase {
    /** 3-min bedtime totem priming while still awake. */
    CONDITIONING,

    /** Deep-sleep silence: nothing plays until the first cue window or the WBTB wake. */
    SILENCE_GATE,

    /** WBTB wake bowl ringing, waiting for a single tap. */
    WBTB_WAKE,

    /** Quiet awake focus after the wake was acknowledged. */
    WBTB_BRIDGE,
    OBSERVING_RETURN,

    /** Ghost Chime windows (passive late-REM, or WBTB rebound); stays here through the afterglow. */
    REM_WINDOWS,

    FINISHED,
}

/** What a scheduled sound is for; the controller maps it to a sound. */
enum class CueKind {
    CONDITIONING,
    GHOST,
    WAKE,
    NOD,
}

/** Mirrors `liminal_events.kind`. */
enum class NightEventKind {
    CONDITIONING_PULSE,
    WBTB_WAKE,
    GHOST_CUE_FIRED,
    GHOST_CUE_DEFERRED,
    CALIBRATION_SKIPPED,
    OUTPUT_REPORT,
    USER_BOOKMARK,
}

/** Mirrors `liminal_sessions.outcome`. */
enum class NightOutcome {
    COMPLETED,
    CANCELLED,
    INTERRUPTED,
}

/** Silent schedule points that change the phase. */
enum class NightBoundaryKind {
    CONDITIONING_END,
    SILENCE_GATE_END,
    WAKE_TIMEOUT,
    BRIDGE_END,
    RETURN_DEADLINE,
    NIGHT_END,

    /** Mattress placement: start listening for movement ahead of the next gated Ghost Chime window (L4). */
    STILLNESS_SAMPLE,
}

data class PlannedCue(
    val kind: CueKind,
    val atElapsed: Long,
    val levelDb: Float,
    /** Ghost Chime window; `null` for other kinds. */
    val windowIndex: Int? = null,
    /** Ladder step within a window, conditioning pulse number or wake attempt. */
    val pulseIndex: Int? = null,
)

data class NightBoundary(
    val kind: NightBoundaryKind,
    val atElapsed: Long,
)

data class NightEvent(
    val kind: NightEventKind,
    val atElapsed: Long,
    val levelDb: Float? = null,
    val windowIndex: Int? = null,
    val pulseIndex: Int? = null,
    /** Voice memo file name (plan 0003 §3); bookmarks only. */
    val audioMemo: String? = null,
    val eventUuid: String? = null,
    val phenomenonTag: String? = null,
    val originalTag: String? = null,
    val inputSource: String = "LEGACY",
    val captureUncertaintyMs: Long? = null,
)

/**
 * Immutable state of one night. Everything is in `elapsedRealtime` (ADR 0001); wall time is
 * only [startedWall], used to place events on the clock via [wallTimeOf].
 */
data class NightRuntime(
    val config: LiminalConfig,
    val startedElapsed: Long,
    val startedWall: Long,
    /** Lights-out: the end of conditioning, or the start when it is skipped. */
    val sleepStartElapsed: Long,
    val phase: NightPhase,
    /** Unplayed cues, sorted by time. */
    val pendingCues: List<PlannedCue>,
    /** Pending phase changes, sorted by time. */
    val boundaries: List<NightBoundary>,
    val events: List<NightEvent> = emptyList(),
    val conditioningCompleted: Boolean = false,
    val wakeAcknowledgedElapsed: Long? = null,
    /** When the night completes by itself; `null` until a WBTB night's rebound windows are known. */
    val endsAtElapsed: Long? = null,
    /** Cues that were too late to play (process death, delayed alarm). */
    val cuesMissed: Int = 0,
    /** Ladder pulses withheld because a bookmark landed in their window. */
    val pulsesCancelled: Int = 0,
    /** The movement sensor should be listening: a [NightBoundaryKind.STILLNESS_SAMPLE] passed and its window has not opened. */
    val stillnessSampling: Boolean = false,
    /** Incremented on every change: the alarm idempotency key. */
    val transitionSeq: Int = 0,
    val endedElapsed: Long? = null,
    val outcome: NightOutcome? = null,
    /** Per-source high-water receipt ledger persisted atomically in the runtime snapshot (U3.2). */
    val receiptLedger: ReceiptLedger = ReceiptLedger(),
    /** Last `transitionSeq` whose cue output was claimed prior to delivery (U3.2). */
    val claimedOutputSeq: Int? = null,
    val anchor: ReturnAnchor? = null,
    val captureFailed: Boolean = false,
    val quietFailed: Boolean = false,
    val outputs: NightOutputs = NightOutputs(),
) {
    val isFinished: Boolean get() = phase == NightPhase.FINISHED

    fun wallTimeOf(elapsed: Long): Long = startedWall + (elapsed - startedElapsed)

    fun count(kind: NightEventKind): Int = events.count { it.kind == kind }
}

/** Result of an alarm: the new state and at most one cue to ring now. */
data class NightTransition(
    val runtime: NightRuntime,
    val cue: PlannedCue?,
)

enum class NightTapKind {
    WAKE_ACKNOWLEDGED,
    BOOKMARKED,
    IGNORED,
}

data class NightTapResult(
    val runtime: NightRuntime,
    val kind: NightTapKind,
    val cancelledPulses: Int = 0,
)
