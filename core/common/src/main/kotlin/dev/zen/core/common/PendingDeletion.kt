package dev.zen.core.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Delete-with-Undo for a list of stored rows, one row at a time.
 *
 * [request] hides a row at once but holds back the real delete, so [undo] brings it back untouched
 * (same id, same attached files). The delete runs on [scope] when [commitPending] is called (the
 * Undo snackbar went away, or the screen was left) or when another row is deleted. Committed ids stay
 * in [hiddenIds], so a row never flashes back before the database re-emits without it; row ids are
 * never reused, so this is safe.
 */
class PendingDeletion(
    private val scope: CoroutineScope,
    private val commit: suspend (Long) -> Unit,
) {
    private val hidden = MutableStateFlow<Set<Long>>(emptySet())
    private val pending = MutableStateFlow<Long?>(null)

    /** Rows to leave out of the list and its totals. */
    val hiddenIds: StateFlow<Set<Long>> = hidden.asStateFlow()

    /** The row that Undo would bring back, or `null`. */
    val pendingId: StateFlow<Long?> = pending.asStateFlow()

    fun request(id: Long) {
        hidden.update { it + id }
        val previous = pending.getAndUpdate { id }
        if (previous != null && previous != id) launchCommit(previous)
    }

    /** Brings [id] back, if it is still the row Undo is offered for; a stale snackbar does nothing. */
    fun undo(id: Long) {
        if (pending.compareAndSet(id, null)) hidden.update { it - id }
    }

    /** Deletes [id] now, if its Undo is still on offer; a stale snackbar does nothing. */
    fun commitPending(id: Long) {
        if (pending.compareAndSet(id, null)) launchCommit(id)
    }

    /** Deletes whatever is pending, because the screen is going away. */
    fun commitPending() {
        pending.getAndUpdate { null }?.let(::launchCommit)
    }

    private fun launchCommit(id: Long) {
        scope.launch { commit(id) }
    }
}
