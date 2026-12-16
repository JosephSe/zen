package dev.zen.core.wrist

/** The watch's answer just before a Ghost Chime window (plan 0003 §5.1). */
enum class WristVerdict {
    /** REM-like: irregular pulse on a still wrist. */
    FIRE_NOW,

    /** Recent wrist movement, or a deep, steady pulse. */
    DEFER,

    /** On the charger, off the wrist or no heart rate: the phone's own gate decides. */
    UNKNOWN,
}

/** What a wrist tap did on the phone; the watch answers with a matching tick. */
enum class WristTapResult {
    BOOKMARKED,
    WAKE_ACKNOWLEDGED,
    BEAD,
    MILESTONE,
    STAGE_COMPLETE,

    /** A night is in its bedtime conditioning, which takes no bookmark. */
    CONDITIONING,

    /** A sit is running, but this tap was not a bead (not a Count stage, or too soon after the last). */
    NOT_COUNTED,

    /** Nothing is running that takes a tap. */
    IGNORED,
}

/** v2 handshake sent by the watch before live practice input (plan 0004 §6.6, U3.3). */
data class WristHandshake(
    val protocolVersion: Int = WristProtocol.PROTOCOL_VERSION,
    val practiceToken: String? = null,
    val stageInstanceId: String? = null,
    val mode: String? = null,
)

/** v2 handshake answer from the authoritative phone; refuses mismatched protocol versions. */
data class WristHandshakeAck(
    val protocolVersion: Int = WristProtocol.PROTOCOL_VERSION,
    val accepted: Boolean,
    val reason: String? = null,
    val practiceToken: String? = null,
    val stageInstanceId: String? = null,
)

/** Versioned v2 wrist input envelope stamped with local watch age (plan 0004 §4.1, U3.3). */
data class WristPracticeInput(
    val protocolVersion: Int = WristProtocol.PROTOCOL_VERSION,
    val practiceToken: String,
    val stageInstanceId: String? = null,
    val eventId: String,
    val kind: String,
    val sourceSequence: Long,
    val sourceBootId: Int,
    val ageMs: Long = 0L,
    val tag: String? = null,
)

/** Durable v2 receipt returned by the phone only after persistence succeeds. */
data class WristPracticeReceipt(
    val protocolVersion: Int = WristProtocol.PROTOCOL_VERSION,
    val practiceToken: String,
    val eventId: String,
    val sourceSequence: Long,
    val status: String,
    val detail: String? = null,
    val timingUncertain: Boolean = false,
)

/** Data Layer paths and payloads. Payloads are short UTF-8 strings; unknown ones decode to `null`. */
object WristProtocol {
    const val PROTOCOL_VERSION = 2
    const val REASON_UNSUPPORTED_VERSION = "UNSUPPORTED_VERSION"

    /** Declared by the phone app (`res/values/wear.xml`). */
    const val PHONE_CAPABILITY = "zen_phone"

    /** Declared by the watch app. */
    const val WATCH_CAPABILITY = "zen_wrist"

    // Phone → watch.

    /** Start sampling heart rate and wrist motion ahead of a gated window. */
    const val QUERY_STATE = "/zen/liminal/query_state"
    const val STOP_SAMPLING = "/zen/liminal/stop_sampling"

    /** A Ghost Chime pulse delivered as a wrist micro-vibration; payload is the pulse index. */
    const val GHOST_TAP = "/zen/liminal/ghost_tap"

    /** Reply to [GHOST_TAP] from a watch that cannot be felt (on its charger): the phone rings instead. Payload is the pulse index. */
    const val GHOST_TAP_DECLINED = "/zen/liminal/ghost_tap_declined"

    /** Reply to [TAP]; payload is a [WristTapResult]. */
    const val TAP_RESULT = "/zen/wrist/tap_result"

    // Watch → phone.

    /** Payload is a [WristVerdict]; sent every minute once ready, until stopped. */
    const val VERDICT = "/zen/liminal/verdict"

    /** One tap on the watch screen: a night bookmark, or a Kriya bead during a Count stage. */
    const val TAP = "/zen/wrist/tap"

    // v2 handshake and durable input/receipt paths (plan 0004 U3.3).
    const val HANDSHAKE = "/zen/v2/handshake"
    const val HANDSHAKE_ACK = "/zen/v2/handshake_ack"
    const val PRACTICE_INPUT = "/zen/v2/input"
    const val PRACTICE_RECEIPT = "/zen/v2/receipt"

    /** Ghost Chime ladders have up to 3 pulses. */
    const val MAX_PULSE = 2

    fun isSupportedVersion(version: Int): Boolean = version == PROTOCOL_VERSION

    fun encode(verdict: WristVerdict): ByteArray = verdict.name.encodeToByteArray()

    fun encode(result: WristTapResult): ByteArray = result.name.encodeToByteArray()

    fun decodeVerdict(data: ByteArray): WristVerdict? = WristVerdict.entries.firstOrNull { it.name == data.decodeToString() }

    fun decodeTapResult(data: ByteArray): WristTapResult? = WristTapResult.entries.firstOrNull { it.name == data.decodeToString() }

    fun encodePulse(pulseIndex: Int): ByteArray = pulseIndex.coerceIn(0, MAX_PULSE).toString().encodeToByteArray()

    fun decodePulse(data: ByteArray): Int = (data.decodeToString().toIntOrNull() ?: 0).coerceIn(0, MAX_PULSE)

    fun encodeHandshake(handshake: WristHandshake): ByteArray = encodeFields(
        listOf(
            handshake.protocolVersion.toString(),
            encodeNullable(handshake.practiceToken),
            encodeNullable(handshake.stageInstanceId),
            encodeNullable(handshake.mode),
        ),
    )

    fun decodeHandshake(data: ByteArray): WristHandshake? {
        val parts = decodeFields(data, expectedCount = 4) ?: return null
        val version = parts[0].toIntOrNull() ?: return null
        return WristHandshake(
            protocolVersion = version,
            practiceToken = decodeNullable(parts[1]),
            stageInstanceId = decodeNullable(parts[2]),
            mode = decodeNullable(parts[3]),
        )
    }

    fun encodeHandshakeAck(ack: WristHandshakeAck): ByteArray = encodeFields(
        listOf(
            ack.protocolVersion.toString(),
            if (ack.accepted) "1" else "0",
            encodeNullable(ack.reason),
            encodeNullable(ack.practiceToken),
            encodeNullable(ack.stageInstanceId),
        ),
    )

    fun decodeHandshakeAck(data: ByteArray): WristHandshakeAck? {
        val parts = decodeFields(data, expectedCount = 5) ?: return null
        val version = parts[0].toIntOrNull() ?: return null
        val accepted =
            when (parts[1]) {
                "1" -> true
                "0" -> false
                else -> return null
            }
        return WristHandshakeAck(
            protocolVersion = version,
            accepted = accepted,
            reason = decodeNullable(parts[2]),
            practiceToken = decodeNullable(parts[3]),
            stageInstanceId = decodeNullable(parts[4]),
        )
    }

    fun encodePracticeInput(input: WristPracticeInput): ByteArray = encodeFields(
        listOf(
            input.protocolVersion.toString(),
            escape(input.practiceToken),
            encodeNullable(input.stageInstanceId),
            escape(input.eventId),
            escape(input.kind),
            input.sourceSequence.toString(),
            input.sourceBootId.toString(),
            input.ageMs.toString(),
        ) + listOfNotNull(input.tag?.let(::escape)),
    )

    fun decodePracticeInput(data: ByteArray): WristPracticeInput? {
        val parts = decodeFields(data, expectedCount = 8) ?: decodeFields(data, expectedCount = 9) ?: return null
        val version = parts[0].toIntOrNull() ?: return null
        val seq = parts[5].toLongOrNull() ?: return null
        val bootId = parts[6].toIntOrNull() ?: return null
        val ageMs = parts[7].toLongOrNull() ?: return null
        return WristPracticeInput(
            protocolVersion = version,
            practiceToken = parts[1],
            stageInstanceId = decodeNullable(parts[2]),
            eventId = parts[3],
            kind = parts[4],
            sourceSequence = seq,
            sourceBootId = bootId,
            ageMs = ageMs,
            tag = parts.getOrNull(8),
        )
    }

    fun encodePracticeReceipt(receipt: WristPracticeReceipt): ByteArray = encodeFields(
        listOf(
            receipt.protocolVersion.toString(),
            escape(receipt.practiceToken),
            escape(receipt.eventId),
            receipt.sourceSequence.toString(),
            escape(receipt.status),
            encodeNullable(receipt.detail),
            if (receipt.timingUncertain) "1" else "0",
        ),
    )

    fun decodePracticeReceipt(data: ByteArray): WristPracticeReceipt? {
        val parts = decodeFields(data, expectedCount = 7) ?: return null
        val version = parts[0].toIntOrNull() ?: return null
        val seq = parts[3].toLongOrNull() ?: return null
        val uncertain =
            when (parts[6]) {
                "1" -> true
                "0" -> false
                else -> return null
            }
        return WristPracticeReceipt(
            protocolVersion = version,
            practiceToken = parts[1],
            eventId = parts[2],
            sourceSequence = seq,
            status = parts[4],
            detail = decodeNullable(parts[5]),
            timingUncertain = uncertain,
        )
    }

    private const val NULL_MARKER = "~"

    private fun encodeNullable(value: String?): String = if (value == null) NULL_MARKER else "=${escape(value)}"

    private fun decodeNullable(raw: String): String? = when {
        raw == NULL_MARKER -> null
        raw.startsWith("=") -> raw.substring(1)
        else -> raw
    }

    private fun escape(value: String): String = buildString(value.length) {
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '|' -> append("\\|")
                else -> append(ch)
            }
        }
    }

    private fun encodeFields(fields: List<String>): ByteArray = fields.joinToString("|").encodeToByteArray()

    private fun decodeFields(data: ByteArray, expectedCount: Int): List<String>? {
        val text = data.decodeToString()
        if (text.isEmpty()) return null
        val out = ArrayList<String>(expectedCount)
        val current = StringBuilder()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\\') {
                if (i + 1 >= text.length) return null
                current.append(text[i + 1])
                i += 2
            } else if (ch == '|') {
                out.add(current.toString())
                current.clear()
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        out.add(current.toString())
        return if (out.size == expectedCount) out else null
    }
}

/** Phone side: the latest verdict from the watch, stamped on arrival in phone `elapsedRealtime`. */
class WristVerdicts {
    val quiet = kotlinx.coroutines.flow.MutableStateFlow<QuietMessage.Result?>(null)

    private data class Received(
        val verdict: WristVerdict,
        val atElapsed: Long,
    )

    @Volatile private var latest: Received? = null

    fun record(verdict: WristVerdict, atElapsed: Long) {
        latest = Received(verdict, atElapsed)
    }

    fun clear() {
        latest = null
    }

    /** The latest verdict if it arrived at or after [notBefore] and within [MAX_AGE_MS] of [nowElapsed]. */
    fun fresh(nowElapsed: Long, notBefore: Long): WristVerdict? = latest
        ?.takeIf { it.atElapsed >= notBefore && nowElapsed - it.atElapsed <= MAX_AGE_MS }
        ?.verdict

    companion object {
        /** Verdicts come every minute; two missed in a row means the watch has gone. */
        const val MAX_AGE_MS = 2 * 60_000L
    }
}

/** Phone side: a feature that handed a Ghost Chime pulse to the watch hears the watch could not buzz it. */
fun interface WristCueDeclineHandler {
    fun onGhostTapDeclined(pulseIndex: Int)
}

/** Phone side: one feature's answer to a wrist tap; `null` when it has nothing running. */
fun interface WristTapHandler {
    suspend fun onWristTap(): WristTapResult?

    /** v2 handshake answer for the currently active practice, or `null` if idle. */
    suspend fun currentHandshake(): WristHandshakeAck? = null

    /** v2 durable practice input handler, or `null` if idle. */
    suspend fun onPracticeInput(input: WristPracticeInput): WristPracticeReceipt? = null

    companion object {
        /** Only one practice runs at a time, so the first answer wins. */
        suspend fun route(handlers: Iterable<WristTapHandler>): WristTapResult {
            for (handler in handlers) handler.onWristTap()?.let { return it }
            return WristTapResult.IGNORED
        }

        suspend fun handshake(handlers: Iterable<WristTapHandler>, request: WristHandshake): WristHandshakeAck {
            if (!WristProtocol.isSupportedVersion(request.protocolVersion)) {
                return WristHandshakeAck(
                    protocolVersion = WristProtocol.PROTOCOL_VERSION,
                    accepted = false,
                    reason = WristProtocol.REASON_UNSUPPORTED_VERSION,
                )
            }
            for (handler in handlers) handler.currentHandshake()?.let { return it }
            return WristHandshakeAck(
                protocolVersion = WristProtocol.PROTOCOL_VERSION,
                accepted = false,
                reason = "NO_ACTIVE_PRACTICE",
            )
        }

        suspend fun routePracticeInput(
            handlers: Iterable<WristTapHandler>,
            input: WristPracticeInput,
        ): WristPracticeReceipt {
            if (!WristProtocol.isSupportedVersion(input.protocolVersion)) {
                return WristPracticeReceipt(
                    protocolVersion = WristProtocol.PROTOCOL_VERSION,
                    practiceToken = input.practiceToken,
                    eventId = input.eventId,
                    sourceSequence = input.sourceSequence,
                    status = WristProtocol.REASON_UNSUPPORTED_VERSION,
                    detail = WristProtocol.REASON_UNSUPPORTED_VERSION,
                )
            }
            for (handler in handlers) handler.onPracticeInput(input)?.let { return it }
            return WristPracticeReceipt(
                protocolVersion = WristProtocol.PROTOCOL_VERSION,
                practiceToken = input.practiceToken,
                eventId = input.eventId,
                sourceSequence = input.sourceSequence,
                status = "IGNORED",
                detail = "NO_ACTIVE_PRACTICE",
            )
        }
    }
}
