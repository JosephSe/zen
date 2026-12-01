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

/** Data Layer paths and payloads. Payloads are short UTF-8 strings; unknown ones decode to `null`. */
object WristProtocol {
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

    /** Ghost Chime ladders have up to 3 pulses. */
    const val MAX_PULSE = 2

    fun encode(verdict: WristVerdict): ByteArray = verdict.name.encodeToByteArray()

    fun encode(result: WristTapResult): ByteArray = result.name.encodeToByteArray()

    fun decodeVerdict(data: ByteArray): WristVerdict? = WristVerdict.entries.firstOrNull { it.name == data.decodeToString() }

    fun decodeTapResult(data: ByteArray): WristTapResult? = WristTapResult.entries.firstOrNull { it.name == data.decodeToString() }

    fun encodePulse(pulseIndex: Int): ByteArray = pulseIndex.coerceIn(0, MAX_PULSE).toString().encodeToByteArray()

    fun decodePulse(data: ByteArray): Int = (data.decodeToString().toIntOrNull() ?: 0).coerceIn(0, MAX_PULSE)
}

/** Phone side: the latest verdict from the watch, stamped on arrival in phone `elapsedRealtime`. */
class WristVerdicts {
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

    companion object {
        /** Only one practice runs at a time, so the first answer wins. */
        suspend fun route(handlers: Iterable<WristTapHandler>): WristTapResult {
            for (handler in handlers) handler.onWristTap()?.let { return it }
            return WristTapResult.IGNORED
        }
    }
}
