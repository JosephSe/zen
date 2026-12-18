package dev.zen.feature.liminal.domain

import dev.zen.core.database.entity.NightAnchorObservation

/** Morning outcome chips (plan 0002 §6), stored in `liminal_sessions.tags_csv`. */
enum class NightTag {
    VIBRATIONS,
    OBE_EXIT,
    LUCID_DREAM,
    HEARD_AWAKE,
    SLEPT_THROUGH,
    WOKE_TOO_FULLY,
    ;

    companion object {
        fun parse(csv: String): Set<NightTag> = csv.split(',').mapNotNull { name -> entries.firstOrNull { it.name == name.trim() } }.toSet()

        /** Stable order (declaration order) so the stored CSV never churns. */
        fun format(tags: Set<NightTag>): String = entries.filter { it in tags }.joinToString(",") { it.name }
    }
}

/** One logged event, placed on the wall clock. */
data class NightLogEvent(
    val kind: NightEventKind,
    val atWall: Long,
    val levelDb: Float? = null,
    val windowIndex: Int? = null,
    val pulseIndex: Int? = null,
    /** Voice memo file name in `filesDir/liminal_memos`; `null` when none (or its file is gone). */
    val audioMemo: String? = null,
    val eventUuid: String? = null,
    val phenomenonTag: String? = null,
    val originalTag: String? = null,
    val inputSource: String = "LEGACY",
    val captureUncertaintyMs: Long? = null,
    val editedAtWall: Long? = null,
    val eventDetail: String? = null,
    val deliveryStatus: String? = null,
    val suppressionReason: String? = null,
    val cueUuid: String? = null,
    val rowId: Long = 0L,
)

/** A finished night as read back from `liminal_sessions` + `liminal_events`. */
data class NightRecord(
    val id: Long,
    val mode: LiminalMode,
    val placementMode: PlacementMode,
    val profileName: String,
    val totemSoundId: String,
    val startedWall: Long,
    val endedWall: Long,
    val conditioningCompleted: Boolean,
    val cuesFired: Int,
    val cuesDeferred: Int,
    val bookmarksCount: Int,
    val outcome: NightOutcome,
    val notes: String = "",
    val tags: Set<NightTag> = emptySet(),
    /** Oldest first. */
    val events: List<NightLogEvent> = emptyList(),
    /** Explicit first-light answer. [RecallStatus.UNKNOWN] is not "no experience". */
    val recallStatus: RecallStatus = RecallStatus.UNKNOWN,
    val bridgeSitStart: Long? = null,
    val carried: Boolean = false,
    val familiar: Boolean? = null,
    val observation: NightAnchorObservation? = null,
    val contract: ContractRecord? = null,
) {
    /**
     * Lights-out: three minutes after the start when conditioning ran (any pulse played or it
     * completed), otherwise the start. Never after the end.
     */
    val lightsOutWall: Long
        get() {
            val conditioned = conditioningCompleted || events.any { it.kind == NightEventKind.CONDITIONING_PULSE }
            return if (conditioned) minOf(startedWall + LiminalTimeline.CONDITIONING_MS, endedWall) else startedWall
        }

    val bookmarks: List<NightLogEvent> get() = events.filter { it.kind == NightEventKind.USER_BOOKMARK }

    /** Bookmarks that carry a voice memo, oldest first. */
    val voiceMemos: List<NightLogEvent> get() = bookmarks.filter { it.audioMemo != null }
}

/** A Ghost Chime that rang shortly before a bookmark: the volume that reached a lucid moment. */
data class SweetSpot(
    val cue: NightLogEvent,
    val bookmark: NightLogEvent,
) {
    val leadMs: Long get() = bookmark.atWall - cue.atWall
}

object SweetSpots {
    /** A cue counts when it rang at most this long before the bookmark (plan 0002 §6). */
    const val WINDOW_MS = 10 * 60 * 1_000L

    /**
     * For each bookmark, the latest Ghost Chime (with a level) in the [WINDOW_MS] before it. Several
     * bookmarks after the same cue yield one spot, credited to the first of them.
     */
    fun find(events: List<NightLogEvent>): List<SweetSpot> {
        val rows = DeliveryLedgerMapper.rows(events)
        val emittedCues = rows.filter { it.status == LedgerStatus.EMITTED }.mapNotNull { it.cueUuid }.toSet()
        val emittedIds = rows.filter { it.status == LedgerStatus.EMITTED }.map { it.id }.toSet()
        val cues = events.filter { event -> confirmedCue(event, emittedCues, emittedIds) }.sortedBy { it.atWall }
        val spots = mutableListOf<SweetSpot>()
        events
            .filter { it.kind == NightEventKind.USER_BOOKMARK }
            .sortedBy { it.atWall }
            .forEach { bookmark ->
                val cue = cues.lastOrNull { it.atWall <= bookmark.atWall && bookmark.atWall - it.atWall <= WINDOW_MS } ?: return@forEach
                if (spots.none { it.cue == cue }) spots += SweetSpot(cue, bookmark)
            }
        return spots
    }

    /**
     * A chime is confirmed only by its own cue id, event id, or — for a legacy row with neither —
     * its own player status. A neighbour at the same wall time never lends its volume.
     */
    internal fun confirmedCue(event: NightLogEvent, emittedCues: Set<String>, emittedIds: Set<String>): Boolean {
        if (event.kind != NightEventKind.GHOST_CUE_FIRED || event.levelDb == null) return false
        val cue = event.cueUuid?.takeIf { it.isNotBlank() }
        if (cue != null) return cue in emittedCues
        val uuid = event.eventUuid?.takeIf { it.isNotBlank() }
        if (uuid != null) return uuid in emittedIds
        return event.deliveryStatus == "EMITTED"
    }

    /** The boost that makes the profile's default Ghost Chime play at [levelDb] (clamped and snapped). */
    fun boostFor(levelDb: Float, profile: AcousticProfile): Float = AcousticLevels.clampBoost(levelDb - profile.whisperFloorDb)

    /** The level the profile's default Ghost Chime plays at once [levelDb] is adopted: the cue's, unless the boost range caps it. */
    fun adoptedLevel(levelDb: Float, profile: AcousticProfile): Float = AcousticLevels.cueLevelDb(profile.whisperFloorDb, boostFor(levelDb, profile))
}
