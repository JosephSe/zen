package dev.zen.feature.liminal.session

import dev.zen.core.common.Clock
import dev.zen.core.wrist.QuietMessage
import dev.zen.core.wrist.QuietMotion
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristVerdicts
import dev.zen.feature.liminal.data.PowerStatus
import dev.zen.feature.liminal.domain.NightRuntime
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.QuietEvidence
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** One durable reservation covers one concurrent phone/watch attempt. Never resume a partial trace. */
class ReturnSampler @Inject constructor(
    private val source: AccelerometerSource,
    private val power: PowerStatus,
    private val wrist: WristLink,
    private val verdicts: WristVerdicts,
    private val clock: Clock,
) {
    private val lock = Mutex()

    fun phoneAvailable() = source.available() && !power.current().isCharging

    fun possible(night: NightRuntime) = when (night.config.placementMode) {
        PlacementMode.MATTRESS_PILLOW -> phoneAvailable()
        PlacementMode.NIGHTSTAND -> night.config.returnPolicy.useWrist && wrist.transportAvailable
    }

    suspend fun collect(token: String, night: NightRuntime): QuietEvidence? = lock.withLock {
        val anchor = requireNotNull(night.anchor)
        val start = requireNotNull(anchor.blockStart)
        val end = start + QuietMotion.BLOCK
        val id = "$token:${anchor.revision}"
        val phone = night.config.placementMode == PlacementMode.MATTRESS_PILLOW
        val watch = night.config.returnPolicy.useWrist && wrist.transportAvailable
        val motion = QuietMotion(start)
        if (clock.elapsedRealtime() - start !in 0..5000) return@withLock null
        if (phone && (!phoneAvailable() || !source.registerQuiet { if (it.atElapsed <= end) motion.add(it, clock.elapsedRealtime()) })) return@withLock null
        try {
            coroutineScope {
                val remote = async {
                    if (!watch) return@async null
                    val wall = clock.currentTimeMillis() - (clock.elapsedRealtime() - start)
                    if (!wrist.send(QuietMessage.START, QuietMessage.Request(id, wall).encode())) return@async null
                    withTimeoutOrNull(end - clock.elapsedRealtime()) {
                        verdicts.quiet.first { it?.id == id && it.endOffset <= clock.elapsedRealtime() - start }
                    }
                }
                if (phone) {
                    val charging = withTimeoutOrNull(end - clock.elapsedRealtime()) { power.observe().first { it.isCharging } }
                    if (charging != null || power.current().isCharging) {
                        remote.cancel()
                        return@coroutineScope null
                    }
                    val local = motion.evaluate(clock.elapsedRealtime())
                    remote.cancel()
                    val report = verdicts.quiet.value?.takeIf { watch && it.id == id && clock.elapsedRealtime() - start - it.endOffset in 0..30_000 }
                    local?.let { QuietEvidence(it.start, it.end, false, report?.settling == true && start + report.endOffset >= it.end - 30_000) }
                } else {
                    remote.await()?.takeIf { clock.elapsedRealtime() - start - it.endOffset in 0..30_000 }?.let {
                        QuietEvidence(start + it.startOffset, start + it.endOffset, true, it.settling)
                    }
                }
            }
        } finally {
            if (phone) source.unregister()
            if (watch) {
                withContext(NonCancellable) {
                    withTimeoutOrNull(2000) { wrist.send(QuietMessage.STOP, id.encodeToByteArray()) }
                }
            }
        }
    }
}
