package dev.zen.feature.liminal.session

import dev.zen.core.common.Clock
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristVerdict
import dev.zen.core.wrist.WristVerdicts
import dev.zen.feature.liminal.domain.GateDecision
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.RemGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Live wrist REM gate (plan 0003 §5.1). At the window's sampling boundary (6 min ahead) it asks the
 * watch to sample heart rate and wrist stillness, and starts [fallback] alongside. The watch pushes a
 * verdict every minute once 3 minutes are in; [evaluateBeforeCue] only reads the latest one, so the
 * controller's mutex never waits on Bluetooth. A fresh `FIRE_NOW` or `DEFER` decides; with no fresh
 * verdict (watch disconnected, charging or off the wrist) [fallback] decides, as if there were no watch.
 */
class PixelWatchRemGate(
    private val link: WristLink,
    private val verdicts: WristVerdicts,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val fallback: RemGate,
) : RemGate {
    private val lock = Any()
    private var askedAt: Long? = null

    /** Messages waiting for the Bluetooth hop, in the order they were sent; guarded by [lock]. */
    private val outbox = ArrayDeque<String>()
    private var draining = false

    override fun beginSampling() {
        fallback.beginSampling()
        val first =
            synchronized(lock) {
                if (askedAt != null) return@synchronized false
                askedAt = clock.elapsedRealtime()
                true
            }
        if (first) send(WristProtocol.QUERY_STATE)
    }

    override suspend fun evaluateBeforeCue(): GateDecision {
        val placementDecision = fallback.evaluateBeforeCue()
        val since = finish()
        val verdict = verdicts.fresh(clock.elapsedRealtime(), notBefore = since ?: Long.MIN_VALUE)
        return when (verdict) {
            WristVerdict.FIRE_NOW -> GateDecision.FireNow
            WristVerdict.DEFER -> GateDecision.Defer(LiminalTimeline.DEFER_BY)
            WristVerdict.UNKNOWN, null -> placementDecision
        }
    }

    override fun stopSampling() {
        fallback.stopSampling()
        finish()
    }

    /** Ends this window's sampling; returns when it was asked for, `null` if it was not. */
    private fun finish(): Long? {
        val since = synchronized(lock) { askedAt.also { askedAt = null } }
        if (since != null) send(WristProtocol.STOP_SAMPLING)
        return since
    }

    /**
     * Fire-and-forget, a missing watch being simply a missing verdict, but in order: one coroutine
     * sends them one after another (and ends when none are left), so a slow `query_state` cannot
     * arrive after the `stop_sampling` that followed it.
     */
    private fun send(path: String) {
        val startDrain =
            synchronized(lock) {
                outbox.addLast(path)
                !draining.also { draining = true }
            }
        if (startDrain) scope.launch { drain() }
    }

    private suspend fun drain() {
        var emptied = false
        try {
            while (true) {
                // Found empty and marked idle in one step, so a message sent meanwhile starts a new drain.
                val next =
                    synchronized(lock) {
                        outbox.removeFirstOrNull().also { if (it == null) draining = false.also { emptied = true } }
                    } ?: return
                link.send(next)
            }
        } finally {
            // After a failed send: the next message starts a new drain for whatever is left.
            if (!emptied) synchronized(lock) { draining = false }
        }
    }
}
