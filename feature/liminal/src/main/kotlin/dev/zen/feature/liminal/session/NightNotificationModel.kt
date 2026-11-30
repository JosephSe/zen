package dev.zen.feature.liminal.session

import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.NightRuntime

/** What the ongoing night notification shows; a pure projection of the runtime. */
data class NightNotificationModel(
    val phase: NightPhase,
    /** Wall time of the next Ghost Chime or wake bowl, `null` when none is pending. */
    val nextCueWall: Long?,
    val bookmarks: Int,
) {
    companion object {
        fun from(runtime: NightRuntime): NightNotificationModel {
            val next = runtime.pendingCues.firstOrNull { it.kind == CueKind.GHOST || it.kind == CueKind.WAKE }
            return NightNotificationModel(
                phase = runtime.phase,
                nextCueWall = next?.atElapsed?.let(runtime::wallTimeOf),
                bookmarks = runtime.count(NightEventKind.USER_BOOKMARK),
            )
        }
    }
}
