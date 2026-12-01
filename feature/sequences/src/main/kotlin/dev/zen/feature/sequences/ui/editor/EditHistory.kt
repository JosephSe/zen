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
    private class Step<T>(
        val before: T,
        val subject: String?,
    )

    private val steps = ArrayDeque<Step<T>>()
    private var lastGroup: String? = null
    private var lastAtMs = 0L
    private var lastUntilBroken = false

    val canUndo: Boolean get() = steps.isNotEmpty()

    /** What the next undo changes, as given to [record] (e.g. one stage's key); `null` for anything else. */
    val nextSubject: String? get() = steps.lastOrNull()?.subject

    /**
     * Records [before] an edit to [subject]. With [untilBroken] the burst (a drag) continues
     * whatever the pause between edits, until [breakBurst] or another group.
     */
    fun record(before: T, group: String?, nowMs: Long, subject: String? = null, untilBroken: Boolean = false) {
        val sameGroup = group != null && group == lastGroup && steps.isNotEmpty()
        val continuesBurst = sameGroup && (lastUntilBroken || nowMs - lastAtMs <= coalesceWindowMs)
        if (!continuesBurst) {
            steps.addLast(Step(before, subject))
            while (steps.size > limit) steps.removeFirst()
        }
        lastGroup = group
        lastAtMs = nowMs
        lastUntilBroken = untilBroken
    }

    /** Ends the current burst: the next edit is a step of its own. */
    fun breakBurst() {
        lastGroup = null
    }

    /** The state before the newest step, or `null` when there is nothing to undo. */
    fun undo(): T? {
        lastGroup = null
        return steps.removeLastOrNull()?.before
    }

    companion object {
        const val DEFAULT_LIMIT = 100
        const val DEFAULT_COALESCE_WINDOW_MS = 1_000L
    }
}
