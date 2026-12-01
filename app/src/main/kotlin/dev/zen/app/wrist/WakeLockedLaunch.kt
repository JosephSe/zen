package dev.zen.app.wrist

import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Launches [block] holding a partial wake lock until it ends, for work that outlives the callback
 * that started it (a Data Layer message returns at once; the phone may sleep before the work is done).
 * The lock is bounded by [timeoutMs] whatever happens, and let go the moment the job completes,
 * fails or is cancelled. Without a power service the work simply runs.
 */
internal fun CoroutineScope.launchHoldingWakeLock(
    power: PowerManager?,
    tag: String,
    timeoutMs: Long,
    block: suspend () -> Unit,
): Job {
    val lock =
        power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag)?.apply {
            setReferenceCounted(false)
            acquire(timeoutMs)
        }
    val job = launch { block() }
    job.invokeOnCompletion { lock?.takeIf { it.isHeld }?.release() }
    return job
}
