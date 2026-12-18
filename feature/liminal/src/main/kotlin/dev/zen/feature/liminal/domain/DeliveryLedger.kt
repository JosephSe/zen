package dev.zen.feature.liminal.domain

/**
 * One playback account for the night trace, home feedback, and journal (plan 0006 §1, slice 0).
 *
 * Only a player-confirmed `EMITTED` status is audible. A missing status, a legacy attempt, and
 * `DELIVERY_UNCERTAIN` stay unconfirmed. Deferrals stay distinct from skips. Rows that share a
 * cue UUID collapse to one opportunity; legacy rows without a UUID stay distinct.
 */
enum class LedgerStatus {
    EMITTED,
    DEFERRED,
    SKIPPED,
    UNCERTAIN,
}

data class LedgerRow(
    val id: String,
    val atWall: Long,
    val status: LedgerStatus,
    val cueUuid: String? = null,
)

object DeliveryLedgerMapper {
    /**
     * Playback rows that share a cue collapse to the strongest terminal status
     * (`EMITTED` over `SKIPPED` over `UNCERTAIN`), independent of input order.
     * Deferrals stay beside that outcome. Legacy rows keep their event id, or a
     * list index when the database stored none, so equal timestamps do not merge.
     */
    fun rows(events: List<NightLogEvent>): List<LedgerRow> {
        val playbackAt = HashMap<String, Int>()
        val out = ArrayList<LedgerRow>(events.size)
        events.forEachIndexed { index, event ->
            val row = rowOf(event, index) ?: return@forEachIndexed
            val cue = row.cueUuid
            if (row.status == LedgerStatus.DEFERRED || cue == null) {
                if (out.none { it.id == row.id }) out += row
                return@forEachIndexed
            }
            val existing = playbackAt[cue]
            if (existing == null) {
                playbackAt[cue] = out.size
                out += row.copy(id = cue)
            } else if (rank(row.status) > rank(out[existing].status)) {
                out[existing] = row.copy(id = cue)
            }
        }
        return out
    }

    fun statusOf(deliveryStatus: String?): LedgerStatus = when (deliveryStatus) {
        "EMITTED" -> LedgerStatus.EMITTED
        "SKIPPED" -> LedgerStatus.SKIPPED
        else -> LedgerStatus.UNCERTAIN
    }

    private fun rank(status: LedgerStatus): Int = when (status) {
        LedgerStatus.EMITTED -> 3
        LedgerStatus.SKIPPED -> 2
        LedgerStatus.UNCERTAIN -> 1
        LedgerStatus.DEFERRED -> 0
    }

    private fun rowOf(event: NightLogEvent, index: Int): LedgerRow? {
        val status = when (event.kind) {
            NightEventKind.GHOST_CUE_DEFERRED -> LedgerStatus.DEFERRED

            NightEventKind.CALIBRATION_SKIPPED -> LedgerStatus.SKIPPED

            NightEventKind.GHOST_CUE_FIRED,
            NightEventKind.WBTB_WAKE,
            NightEventKind.CONDITIONING_PULSE,
            -> statusOf(event.deliveryStatus)

            NightEventKind.OUTPUT_REPORT -> if (event.deliveryStatus == "SKIPPED") LedgerStatus.SKIPPED else return null

            else -> return null
        }
        val cue = event.cueUuid?.takeIf { it.isNotBlank() }
        val eventId = event.eventUuid?.takeIf { it.isNotBlank() }
        val id = when {
            status == LedgerStatus.DEFERRED -> eventId ?: "defer:$index:${cue ?: event.atWall}"
            eventId != null -> eventId
            else -> "legacy:${event.kind.name}:${event.atWall}:${event.windowIndex}:${event.pulseIndex}:${event.levelDb}:${event.audioMemo}:${event.eventDetail}:$status"
        }
        return LedgerRow(id, event.atWall, status, cue)
    }
}
