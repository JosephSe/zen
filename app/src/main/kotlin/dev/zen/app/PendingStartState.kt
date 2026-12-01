package dev.zen.app

import android.os.Bundle
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId

/** Keeps a sit waiting on the notification-permission answer across activity recreation (rotation). */
internal object PendingStartState {
    private const val KEY_ID = "pending_start_sequence_id"
    private const val KEY_DEPTH = "pending_start_depth"

    fun save(outState: Bundle, pending: Pair<SequenceId, SadhanaDepth>?) {
        val (id, depth) = pending ?: return
        outState.putLong(KEY_ID, id.value)
        outState.putString(KEY_DEPTH, depth.name)
    }

    fun restore(savedState: Bundle?): Pair<SequenceId, SadhanaDepth>? {
        if (savedState == null || !savedState.containsKey(KEY_ID)) return null
        val depth = SadhanaDepth.entries.firstOrNull { it.name == savedState.getString(KEY_DEPTH) } ?: SadhanaDepth.DAILY
        return SequenceId(savedState.getLong(KEY_ID)) to depth
    }
}
