package dev.zen.core.common

/** Input event kind for the versioned [PracticeInput] envelope (plan 0004 §4.1, U3.2). */
enum class PracticeInputKind {
    COUNT_TAP,
    NIGHT_BOOKMARK,
    NIGHT_WAKE_ACK,
}

/** Input origin used for per-source high-water deduplication. */
enum class PracticeInputSource {
    PHONE_TOUCH,
    PHONE_KEY,
    WRIST,
}

/** Outcome returned by the authoritative phone controller after persistence. */
enum class ReceiptStatus {
    ACCEPTED,
    DUPLICATE,
    UNSUPPORTED_VERSION,
    STALE_TOKEN,
    REJECTED_OUT_OF_ORDER,
    REJECTED_STALE,
    SAVE_FAILED,
    IGNORED,
}

/**
 * Versioned practice input envelope (plan 0004 §4.1).
 *
 * Phone controllers validate token, stage, freshness, and per-source monotonic sequence before
 * mutating runtime state and persist the resulting [ReceiptLedger] in the same DataStore write.
 */
data class PracticeInput(
    val protocolVersion: Int = CURRENT_PROTOCOL_VERSION,
    val practiceToken: String,
    val stageInstanceId: String? = null,
    val eventId: String,
    val inputKind: PracticeInputKind,
    val source: PracticeInputSource,
    val sourceSequence: Long,
    val sourceBootId: Int,
    val ageMs: Long = 0L,
    val payload: String? = null,
) {
    companion object {
        const val CURRENT_PROTOCOL_VERSION = 2
        const val MAX_COUNT_AGE_MS = 2_000L
    }
}

/** Durable acknowledgement emitted only after the phone persists the runtime and receipt ledger. */
data class PracticeReceipt(
    val protocolVersion: Int = PracticeInput.CURRENT_PROTOCOL_VERSION,
    val practiceToken: String,
    val eventId: String,
    val source: PracticeInputSource,
    val sourceSequence: Long,
    val status: ReceiptStatus,
    val detail: String? = null,
    val timingUncertain: Boolean = false,
)

data class SourceReceiptState(
    val highWaterSeq: Long,
    val lastEventId: String,
    val lastReceipt: PracticeReceipt,
)

/** Per-token/source high-water deduplication ledger stored inside runtime snapshots. */
data class ReceiptLedger(
    val bySource: Map<PracticeInputSource, SourceReceiptState> = emptyMap(),
) {
    /**
     * Validates [input] against [activeToken], [activeStageInstanceId], and stored high-water marks.
     * Returns a non-null terminal [PracticeReceipt] if [input] is a duplicate or must be rejected,
     * or `null` if [input] is fresh and eligible to mutate runtime state.
     */
    fun preflight(
        input: PracticeInput,
        activeToken: String,
        activeStageInstanceId: String? = null,
    ): PracticeReceipt? {
        if (input.protocolVersion != PracticeInput.CURRENT_PROTOCOL_VERSION) {
            return PracticeReceipt(
                protocolVersion = PracticeInput.CURRENT_PROTOCOL_VERSION,
                practiceToken = input.practiceToken,
                eventId = input.eventId,
                source = input.source,
                sourceSequence = input.sourceSequence,
                status = ReceiptStatus.UNSUPPORTED_VERSION,
                detail = "UNSUPPORTED_VERSION",
            )
        }
        if (input.practiceToken != activeToken) {
            return PracticeReceipt(
                practiceToken = input.practiceToken,
                eventId = input.eventId,
                source = input.source,
                sourceSequence = input.sourceSequence,
                status = ReceiptStatus.STALE_TOKEN,
                detail = "STALE_TOKEN",
            )
        }
        val existing = bySource[input.source]
        if (existing != null) {
            if (input.eventId == existing.lastEventId) {
                return existing.lastReceipt.copy(status = ReceiptStatus.DUPLICATE)
            }
            if (input.sourceSequence <= existing.highWaterSeq) {
                return PracticeReceipt(
                    practiceToken = input.practiceToken,
                    eventId = input.eventId,
                    source = input.source,
                    sourceSequence = input.sourceSequence,
                    status = ReceiptStatus.REJECTED_OUT_OF_ORDER,
                    detail = "OUT_OF_ORDER",
                )
            }
        }
        if (input.inputKind == PracticeInputKind.COUNT_TAP) {
            if (activeStageInstanceId != null && input.stageInstanceId != null && input.stageInstanceId != activeStageInstanceId) {
                return PracticeReceipt(
                    practiceToken = input.practiceToken,
                    eventId = input.eventId,
                    source = input.source,
                    sourceSequence = input.sourceSequence,
                    status = ReceiptStatus.REJECTED_STALE,
                    detail = "STAGE_MISMATCH",
                )
            }
            if (input.ageMs > PracticeInput.MAX_COUNT_AGE_MS) {
                return PracticeReceipt(
                    practiceToken = input.practiceToken,
                    eventId = input.eventId,
                    source = input.source,
                    sourceSequence = input.sourceSequence,
                    status = ReceiptStatus.REJECTED_STALE,
                    detail = "EXPIRED_COUNT",
                )
            }
        }
        return null
    }

    /** Records a newly accepted or ignored outcome for [input] at its new high-water sequence. */
    fun record(input: PracticeInput, receipt: PracticeReceipt): ReceiptLedger = copy(
        bySource =
        bySource +
            (
                input.source to
                    SourceReceiptState(
                        highWaterSeq = input.sourceSequence,
                        lastEventId = input.eventId,
                        lastReceipt = receipt,
                    )
                ),
    )
}
