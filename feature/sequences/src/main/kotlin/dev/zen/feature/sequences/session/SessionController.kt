package dev.zen.feature.sequences.session

import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeReceipt
import dev.zen.core.common.ReceiptStatus
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.GroundArm
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.TapFeedback
import kotlinx.coroutines.flow.StateFlow

/** The running (or just-finished) session. [token] is the alarm idempotency namespace for this sit. */
data class ActiveSession(
    val token: String,
    val runtime: SessionRuntime,
)

enum class StartResult {
    STARTED,
    GROUND_UNAVAILABLE,
    NOT_FOUND,

    /** Another sit or a Liminal night is already active. */
    BUSY,

    /** The sequence plays more than [dev.zen.feature.sequences.domain.SequenceRules.PLAYED_STAGES_MAX] stages; it was saved before the editor capped it. */
    TOO_LONG,
}

/**
 * App-scoped owner of the one active sadhana session (plan §6.2). Every state change runs inside
 * a short mutex (< 50 ms: timeline step, alarm, snapshot, log); bells are launched afterwards on
 * the application scope and are never awaited.
 */
interface SessionController {
    suspend fun startGround(id: SequenceId, depth: SadhanaDepth, arm: GroundArm): StartResult = StartResult.GROUND_UNAVAILABLE
    suspend fun groundEvent(token: String, transition: Int, at: Long, event: GroundEvent) = Unit

    /** `null` when idle; a finished session stays until [dismissFinished] or the next [start]. */
    val session: StateFlow<ActiveSession?>

    /** Starts a sit of [sequenceId] scaled to [depth] (plan 0003 §2.1); the stored sequence is never changed. */
    suspend fun start(sequenceId: SequenceId, depth: SadhanaDepth = SadhanaDepth.DAILY): StartResult

    suspend fun startWithArrival(sequenceId: SequenceId, depth: SadhanaDepth, arrival: ArrivalPreludePlan): StartResult = start(sequenceId, depth)

    suspend fun pause()

    suspend fun resume()

    suspend fun skip()

    suspend fun stopArrival() = Unit

    suspend fun end()

    /** Count-stage breath tap (screen tap, Volume Down or the watch). `null` when ignored. [feelOnPhone] `false` (a wrist tap) skips the phone's tick. */
    suspend fun recordCountTap(feelOnPhone: Boolean = true): TapFeedback?

    /** Versioned input handler with durable receipt deduplication (plan 0004 §4.1, U3.2). */
    suspend fun handlePracticeInput(input: PracticeInput): PracticeReceipt = PracticeReceipt(
        practiceToken = input.practiceToken,
        eventId = input.eventId,
        source = input.source,
        sourceSequence = input.sourceSequence,
        status = ReceiptStatus.IGNORED,
    )

    /** Exact-alarm delivery. Stale or duplicate `token`/`sequenceNumber` pairs are ignored. */
    suspend fun onAlarm(token: String, sequenceNumber: Int)

    /** Rebuilds the session from `active_session` after process death (see plan §6.2.3). */
    suspend fun restoreIfNeeded()

    fun dismissFinished()
}

enum class GroundEvent { PAIR, SUSPEND, EXPIRE }
