package dev.zen.core.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * When a practice's foreground service shows its notification and when it stops. [show] runs while
 * [practice] is under way, [windDown] lets the last sound of a finished one play out, and [stop]
 * runs once nothing is left to do. A practice that starts during a wind-down cancels it.
 *
 * [restore] must be safe to call at any time: after a process death it brings the saved practice
 * back, so it is awaited before an empty [practice] is believed or a command is applied.
 */
class PracticeServiceLifecycle<S : Any>(
    private val scope: CoroutineScope,
    private val practice: StateFlow<S?>,
    private val restore: suspend () -> Unit,
    private val isFinished: (S) -> Boolean,
    private val show: (S) -> Unit,
    private val windDown: suspend (S) -> Unit,
    private val stop: () -> Unit,
) {
    /** The finished practice's wind-down, running or done; `null` while there is none. */
    private var windDownJob: Job? = null

    /** Call from `onCreate`. Each of [refreshes] shows the current practice again. */
    fun observe(refreshes: Flow<Unit>) {
        scope.launch {
            restore()
            practice
                .combine(refreshes.onStart { emit(Unit) }) { current, _ -> current }
                .collect { current ->
                    when {
                        // A wind-down in progress stops the service itself.
                        current == null -> if (windDownJob == null) stop()

                        isFinished(current) -> if (windDownJob == null) windDownJob = windDownThenStop(current)

                        else -> {
                            windDownJob?.cancel()
                            windDownJob = null
                            show(current)
                        }
                    }
                }
        }
    }

    /** Call from `onStartCommand`, with what the intent asks of the practice, if anything. */
    fun onStartCommand(command: (suspend () -> Unit)?) {
        scope.launch {
            restore()
            command?.invoke()
        }
    }

    private fun windDownThenStop(finished: S): Job = scope.launch {
        windDown(finished)
        stop()
    }
}
