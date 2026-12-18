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
    fun rows(events: List<NightLogEvent>): List<LedgerRow> {
        val mapped = events.mapNotNull { event -> rowOf(event) }
        val seenCues = HashSet<String>()
        return mapped.filter { row ->
            val cue = row.cueUuid
            if (cue.isNullOrBlank()) true else seenCues.add(cue)
        }.distinctBy { it.id }
    }

    fun statusOf(deliveryStatus: String?): LedgerStatus = when (deliveryStatus) {
        "EMITTED" -> LedgerStatus.EMITTED
        "SKIPPED" -> LedgerStatus.SKIPPED
        else -> LedgerStatus.UNCERTAIN
    }

    private fun rowOf(event: NightLogEvent): LedgerRow? {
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
        val id = cue ?: event.eventUuid?.takeIf { it.isNotBlank() }
            ?: "legacy:${event.kind.name}:${event.atWall}:${event.windowIndex}:${event.pulseIndex}:$status"
        return LedgerRow(id, event.atWall, status, cue)
    }
}
