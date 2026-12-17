package dev.zen.core.audio

import dev.zen.core.common.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Priority ordering for tactile arbitration (plan 0004 §3.8, U3.2):
 * `USER_STOP > CAPTURE_ACK > STAGE_BOUNDARY > WAVE > PREVIEW`.
 */
enum class SensoryPriority(val rank: Int) {
    PREVIEW(1),
    WAVE(2),
    STAGE_BOUNDARY(3),
    CAPTURE_ACK(4),
    USER_STOP(5),
}

/**
 * Central priority arbiter over [HapticCuePlayer] so UI capture acknowledgements never compete
 * with or queue behind wave/boundary vibrations, stale acknowledgements (> 500 ms) are dropped,
 * and stage boundaries suspend lower-priority wave haptics cleanly.
 */
interface SensoryArbiter {
    /**
     * Requests actuator ownership for [durationMs] at [priority]. Returns `true` if [effect] was
     * invoked, or `false` if suppressed/dropped (stale capture ack or higher priority active).
     */
    fun request(
        priority: SensoryPriority,
        createdAtElapsed: Long,
        durationMs: Long = 0L,
        effect: (HapticCuePlayer) -> Unit,
    ): Boolean

    /** Immediately stops active vibrations at [SensoryPriority.USER_STOP]. */
    fun stopAll()
}

@Singleton
class SensoryArbiterImpl
@Inject
constructor(
    private val haptics: HapticCuePlayer,
    private val clock: Clock,
) : SensoryArbiter {
    private val lock = Any()
    private var activePriority: SensoryPriority? = null
    private var activeUntilElapsed: Long = 0L

    override fun request(
        priority: SensoryPriority,
        createdAtElapsed: Long,
        durationMs: Long,
        effect: (HapticCuePlayer) -> Unit,
    ): Boolean {
        val now = clock.elapsedRealtime()
        if (priority == SensoryPriority.CAPTURE_ACK && now - createdAtElapsed > STALE_ACK_MS) {
            return false
        }
        val granted =
            synchronized(lock) {
                val current = activePriority
                val stillActive = current != null && now < activeUntilElapsed
                if (stillActive && priority.rank < current.rank) {
                    return@synchronized false
                }
                activePriority = priority
                activeUntilElapsed = now + durationMs.coerceAtLeast(0L)
                true
            }
        if (!granted) return false
        GroundInterference.mark(now, durationMs)
        effect(haptics)
        return true
    }

    override fun stopAll() {
        val now = clock.elapsedRealtime()
        val hadActive =
            synchronized(lock) {
                val active = activePriority != null && now < activeUntilElapsed
                activePriority = null
                activeUntilElapsed = 0L
                active
            }
        if (hadActive) haptics.cancel()
    }

    companion object {
        /** Plan 0004 §3.8: drop stale UI acknowledgements after 500 ms instead of queuing. */
        const val STALE_ACK_MS = 500L
    }
}

/** Output and direct input invalidate pending impacts as well as the ringing tail. */
object GroundInterference {
    @Volatile private var until = Long.MIN_VALUE

    @Synchronized fun mark(now: Long, duration: Long = 0) {
        until = maxOf(until, now + duration + 300)
    }
    fun masked(now: Long) = now <= until || ZenVibration.activeAt(now - 300)
}
