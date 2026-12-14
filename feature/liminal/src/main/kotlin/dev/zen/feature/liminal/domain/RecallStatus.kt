package dev.zen.feature.liminal.domain

/**
 * Whether the owner has finished first-light recall (plan 0004 §7.2, U4).
 *
 * Only [COMPLETE] and [LATER] are written by an explicit action. [UNKNOWN] is the migrated and
 * not-yet-answered state. It is not evidence that nothing was experienced.
 */
enum class RecallStatus {
    UNKNOWN,
    COMPLETE,
    LATER,
    ;

    companion object {
        fun parse(raw: String?): RecallStatus = entries.firstOrNull { it.name == raw } ?: UNKNOWN
    }
}

/** Which journal surface may render. A chart waits for Save, Later, or an explicit evidence request. */
enum class JournalSurface {
    RECALL,
    TRACE,
}

fun journalSurface(status: RecallStatus, evidenceRequested: Boolean): JournalSurface = when {
    evidenceRequested -> JournalSurface.TRACE
    status == RecallStatus.UNKNOWN -> JournalSurface.RECALL
    else -> JournalSurface.TRACE
}
