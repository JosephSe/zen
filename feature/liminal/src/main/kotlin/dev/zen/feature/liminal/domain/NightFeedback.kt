package dev.zen.feature.liminal.domain

private fun NightRecord.overnightCues() = events.filter {
    it.kind == NightEventKind.GHOST_CUE_FIRED ||
        (it.kind == NightEventKind.OUTPUT_REPORT && it.eventDetail == CueKind.GHOST.name)
}

/** Minimal home summary. Journal text, tags and memos stay out of the home state. */
data class NightPlayback(val id: Long, val summary: String)

fun NightRecord.playback(): NightPlayback {
    val rows = DeliveryLedgerMapper.rows(events.filter { it.kind == NightEventKind.GHOST_CUE_FIRED || it.kind == NightEventKind.GHOST_CUE_DEFERRED || it.kind == NightEventKind.OUTPUT_REPORT })
    val played = rows.count { it.status == LedgerStatus.EMITTED }
    val skipped = rows.count { it.status == LedgerStatus.SKIPPED }
    val deferred = rows.count { it.status == LedgerStatus.DEFERRED }
    val unknown = rows.count { it.status == LedgerStatus.UNCERTAIN }
    val cues = overnightCues()
    val summary = when {
        contract?.contract?.captureOnly == true -> "Capture only · No chimes scheduled"
        played > 0 -> "$played played" + if (skipped > 0) " · $skipped skipped" else ""
        skipped > 0 -> "$skipped skipped · Check why"
        deferred > 0 || cuesDeferred > 0 -> "Delayed · No playback recorded"
        unknown > 0 || cues.isNotEmpty() -> "Playback unconfirmed"
        else -> "No chime playback recorded"
    }
    return NightPlayback(id, summary)
}

/** Only the player can confirm output. Earlier logs recorded attempts, never audibility. */
internal fun NightRecord.chimeFeedback(): String {
    if (contract?.contract?.captureOnly == true) return "Silent night · Capture only was selected. No sounds were scheduled."
    val rows = DeliveryLedgerMapper.rows(events.filter { it.kind == NightEventKind.GHOST_CUE_FIRED || it.kind == NightEventKind.GHOST_CUE_DEFERRED || it.kind == NightEventKind.OUTPUT_REPORT })
    val cues = overnightCues()
    val emitted = rows.count { it.status == LedgerStatus.EMITTED }
    val skipped = cues.filter { it.deliveryStatus == "SKIPPED" }
    val unknown = rows.count { it.status == LedgerStatus.UNCERTAIN }
    val deferred = rows.count { it.status == LedgerStatus.DEFERRED }
    return buildList {
        if (cues.isEmpty()) add("No overnight chime playback recorded.")
        if (emitted > 0) add("$emitted played. If you heard nothing, try the sound check from your pillow.")
        if (unknown > 0) add("$unknown attempted · Playback unconfirmed.")
        if (deferred > 0 || cuesDeferred > 0) add("Delayed ${maxOf(deferred, cuesDeferred)} times by the stillness check.")
        skipped.groupingBy { it.suppressionReason }.eachCount().forEach { (reason, count) ->
            val why = when (reason) {
                "DND" -> "Do Not Disturb was active."
                "MUTED" -> "Volume was off."
                "CALIBRATION" -> "Sound setup changed. Recheck calibration."
                "SENSOR" -> "Stillness could not be verified."
                "SHELTER", "RECORDING" -> "Zen protected a bookmark or memo."
                "QUIET" -> "Quiet mode was on."
                "CUTOFF" -> "The morning cutoff had passed."
                "BUDGET" -> "The sound limit was reached."
                "STALE" -> "The cue arrived too late."
                "ENDED" -> "The night had ended."
                else -> "Playback was unavailable."
            }
            add("$count skipped · $why")
        }
    }.joinToString("\n")
}
