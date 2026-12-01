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

    /** Fire-and-forget: a missing watch is simply a missing verdict. */
    private fun send(path: String) {
        scope.launch { link.send(path) }
    }
}
