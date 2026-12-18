package dev.zen.feature.liminal.session

import dev.zen.core.common.PhenomenonTag
import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeReceipt
import dev.zen.core.common.ReceiptStatus
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightRuntime
import dev.zen.feature.liminal.domain.NightTapKind
import dev.zen.feature.liminal.domain.ReturnAction
import kotlinx.coroutines.flow.StateFlow

/** The running (or just-finished) night. [token] namespaces its alarms. */
data class ActiveNight(
    val token: String,
    val runtime: NightRuntime,
)

enum class NightStartResult {
    STARTED,
    NEEDS_CALIBRATION,

    /** A night or a daytime sit is already active. */
    BUSY,

    /** The chosen slot is already past the cutoff. Nothing was armed. */
    NOT_SCHEDULABLE,
}

/**
 * App-scoped owner of the one Liminal night (plan 0002 §7). State changes run inside a short
 * mutex (timeline step, alarm, snapshot, log); cues are launched afterwards and never awaited.
 */
interface LiminalController {
    /** `null` when idle; a finished night stays until [dismissFinished] or the next [start]. */
    val night: StateFlow<ActiveNight?>

    suspend fun start(config: LiminalConfig): NightStartResult

    suspend fun returnAction(action: ReturnAction) = Unit
    suspend fun setQuiet(quiet: Boolean) = Unit

    /** Blind single tap: acknowledges a ringing WBTB wake, otherwise bookmarks. [feelOnPhone] `false` (a wrist tap) skips the phone's tick. */
    suspend fun tap(feelOnPhone: Boolean = true): NightTapKind

    suspend fun glyph(tag: PhenomenonTag): NightTapKind = NightTapKind.IGNORED

    /** Versioned input handler with durable receipt deduplication (plan 0004 §4.1, U3.2). */
    suspend fun handlePracticeInput(input: PracticeInput): PracticeReceipt = PracticeReceipt(
        practiceToken = input.practiceToken,
        eventId = input.eventId,
        source = input.source,
        sourceSequence = input.sourceSequence,
        status = ReceiptStatus.IGNORED,
    )

    /** `true` while a dark-screen voice memo is recording (plan 0003 §3). */
    val recordingMemo: StateFlow<Boolean>

    /**
     * 2-finger hold: bookmarks now (like a tap) and starts recording a memo for that bookmark.
     * Only after conditioning, outside a ringing wake, and when the night has voice recall on.
     * `true` when recording started; a bookmark made before the microphone failed stays.
     */
    suspend fun startVoiceMemo(): Boolean

    /** Fingers lifted or the screen left: finalizes the memo and links it to its bookmark. The 3-minute ceiling and the night ending do the same. */
    suspend fun stopVoiceMemo()

    /** End Night (1.5 s hold or the notification action). */
    suspend fun end()

    /** Exact-alarm delivery. Stale or duplicate `token`/`sequenceNumber` pairs are ignored. */
    suspend fun onAlarm(token: String, sequenceNumber: Int)

    /** Rebuilds the night from `active_liminal` after process death. */
    suspend fun restoreIfNeeded()

    fun dismissFinished()
}
