package dev.zen.feature.sequences.ui.editor

/**
 * Undo stack for the editor buffer.
 *
 * [record] is called with the state *before* each edit. Edits of the same non-null `group` that
 * follow each other within [coalesceWindowMs] (typing a name, dragging a slider, tapping a stepper)
 * form one step, so a single undo returns to the state before the burst. Only the newest [limit]
 * steps are kept.
 */
internal class EditHistory<T>(
    private val limit: Int = DEFAULT_LIMIT,
    private val coalesceWindowMs: Long = DEFAULT_COALESCE_WINDOW_MS,
) {
    private val steps = ArrayDeque<T>()
    private var lastGroup: String? = null
    private var lastAtMs = 0L

    val canUndo: Boolean get() = steps.isNotEmpty()

    fun record(before: T, group: String?, nowMs: Long) {
        val continuesBurst = group != null && group == lastGroup && nowMs - lastAtMs <= coalesceWindowMs && steps.isNotEmpty()
        if (!continuesBurst) {
            steps.addLast(before)
            while (steps.size > limit) steps.removeFirst()
        }
        lastGroup = group
        lastAtMs = nowMs
    }

    /** The state before the newest step, or `null` when there is nothing to undo. */
    fun undo(): T? {
        lastGroup = null
        return steps.removeLastOrNull()
    }

    companion object {
        const val DEFAULT_LIMIT = 100
        const val DEFAULT_COALESCE_WINDOW_MS = 1_000L
    }
}
