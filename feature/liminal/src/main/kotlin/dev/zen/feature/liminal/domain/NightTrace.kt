package dev.zen.feature.liminal.domain

import kotlin.math.abs

/** A cue Zen can place on the clock. Untimed extras stay in [NightTrace.uncertainOutputs]. */
enum class OutputKind {
    EMITTED,
    DEFERRED,
    SKIPPED,
    UNCERTAIN,
}

data class OutputMark(
    val id: String,
    val atWall: Long,
    val kind: OutputKind,
)

data class RecallMark(
    val atWall: Long,
    val hasMemo: Boolean,
)

data class PracticeSpan(
    val startWall: Long,
    val endWall: Long,
    val minutes: Int,
)

/** One row in the semantic event list that mirrors the canvas. */
sealed class TraceFact {
    abstract val atWall: Long

    data class Practice(
        val startWall: Long,
        val endWall: Long,
        val minutes: Int,
    ) : TraceFact() {
        override val atWall: Long get() = startWall
    }

    data class Sleep(
        val startWall: Long,
        val endWall: Long,
        val kind: SleepBandKind,
    ) : TraceFact() {
        override val atWall: Long get() = startWall
    }

    data class Gap(
        val startWall: Long,
        val endWall: Long,
    ) : TraceFact() {
        override val atWall: Long get() = startWall
    }

    data class Output(
        override val atWall: Long,
        val kind: OutputKind,
        val id: String,
    ) : TraceFact()

    data class Recall(
        override val atWall: Long,
        val hasMemo: Boolean,
    ) : TraceFact()
}

/**
 * Aligned practice, estimated-sleep, output, and recollection tracks (plan 0004 §3.7, U4.2).
 *
 * [windowStart] reaches back to a preceding sit so that sit is visible. Sleep bands stay clipped
 * to the night. The return bracket is independent of sleep estimates.
 */
data class NightTrace(
    val windowStart: Long,
    val windowEnd: Long,
    val practice: List<PracticeSpan>,
    val sleepBands: List<SleepBand>,
    val outputs: List<OutputMark>,
    val recalls: List<RecallMark>,
    val facts: List<TraceFact>,
    val uncertainOutputs: Int,
    val sleep: AssembledSleep,
    val sleepRead: Boolean,
    val quietInterval: LongRange? = null,
)

object NightTraceBuilder {
    fun build(
        night: NightRecord,
        sits: List<PracticeSit>,
        sleepIntervals: List<SleepStageInterval> = emptyList(),
        preferredOriginId: String? = null,
        sleepRead: Boolean = false,
    ): NightTrace {
        val practice =
            PracticeCorrelationAnalyzer.sitsBefore(night, sits).map { sit ->
                PracticeSpan(sit.startedWall, sit.endedWall, sit.meditatedSeconds / 60)
            }
        val windowStart = (practice.map { it.startWall } + night.startedWall).min()
        val windowEnd = maxOf(night.endedWall, windowStart + 1L)
        val sleep =
            if (sleepRead) {
                SleepTraceAssembler.assemble(sleepIntervals, night.startedWall, night.endedWall, preferredOriginId)
            } else {
                AssembledSleep.EMPTY
            }
        val outputs = marksOf(night)
        val recalls =
            night.events.filter { it.kind == NightEventKind.USER_BOOKMARK }.map { event ->
                RecallMark(event.atWall, event.audioMemo != null)
            }
        return NightTrace(
            windowStart = windowStart,
            windowEnd = windowEnd,
            practice = practice,
            sleepBands = sleep.bands,
            outputs = outputs.marks,
            recalls = recalls,
            facts = factsOf(night, practice, sleep, outputs.marks, recalls, sleepRead),
            uncertainOutputs = outputs.uncertain,
            sleep = sleep,
            sleepRead = sleepRead,
            quietInterval = night.observation?.let { row ->
                val start = row.evidenceStartWall
                val end = row.evidenceEndWall
                if (start != null && end != null && end > start) start..end else null
            },
        )
    }

    private data class Marks(
        val marks: List<OutputMark>,
        val uncertain: Int,
    )

    private fun marksOf(night: NightRecord): Marks {
        val marks = DeliveryLedgerMapper.rows(night.events).map { row ->
            OutputMark(row.id, row.atWall, row.status.toOutput())
        }
        val emitted = marks.count { it.kind == OutputKind.EMITTED }
        val uncertainRows = marks.count { it.kind == OutputKind.UNCERTAIN }
        val deferred = marks.count { it.kind == OutputKind.DEFERRED }
        val uncertain = uncertainRows +
            (night.cuesFired - emitted - uncertainRows).coerceAtLeast(0) +
            (night.cuesDeferred - deferred).coerceAtLeast(0)
        return Marks(marks, uncertain)
    }

    private fun factsOf(
        night: NightRecord,
        practice: List<PracticeSpan>,
        sleep: AssembledSleep,
        outputs: List<OutputMark>,
        recalls: List<RecallMark>,
        sleepRead: Boolean,
    ): List<TraceFact> {
        val facts = mutableListOf<TraceFact>()
        practice.forEach { facts += TraceFact.Practice(it.startWall, it.endWall, it.minutes) }
        if (sleepRead && !sleep.needsChoice) {
            sleep.bands.forEach { facts += TraceFact.Sleep(it.startWall, it.endWall, it.kind) }
            facts += gaps(night, sleep.bands)
        }
        outputs.forEach { facts += TraceFact.Output(it.atWall, it.kind, it.id) }
        recalls.forEach { facts += TraceFact.Recall(it.atWall, it.hasMemo) }
        return facts.sortedWith(compareBy<TraceFact> { it.atWall }.thenBy { order(it) })
    }

    private fun gaps(night: NightRecord, bands: List<SleepBand>): List<TraceFact.Gap> {
        if (night.endedWall <= night.startedWall) return emptyList()
        val gaps = mutableListOf<TraceFact.Gap>()
        var cursor = night.startedWall
        bands.sortedBy { it.startWall }.forEach { band ->
            val from = maxOf(band.startWall, night.startedWall)
            if (from > cursor) gaps += TraceFact.Gap(cursor, from)
            cursor = maxOf(cursor, minOf(band.endWall, night.endedWall))
        }
        if (cursor < night.endedWall) gaps += TraceFact.Gap(cursor, night.endedWall)
        return gaps.filter { it.endWall > it.startWall }
    }

    private fun LedgerStatus.toOutput(): OutputKind = when (this) {
        LedgerStatus.EMITTED -> OutputKind.EMITTED
        LedgerStatus.DEFERRED -> OutputKind.DEFERRED
        LedgerStatus.SKIPPED -> OutputKind.SKIPPED
        LedgerStatus.UNCERTAIN -> OutputKind.UNCERTAIN
    }

    private fun order(fact: TraceFact): Int = when (fact) {
        is TraceFact.Practice -> 0
        is TraceFact.Sleep -> 1
        is TraceFact.Gap -> 2
        is TraceFact.Output -> 3
        is TraceFact.Recall -> 4
    }
}

/** Same-valued facts stay distinct. [List.indexOf] would return the first equal row. */
fun evidenceIndex(facts: List<TraceFact>, fact: TraceFact): Int = facts.indexOfFirst { it === fact }

fun factsInWindow(facts: List<TraceFact>, start: Long, end: Long): List<TraceFact> = facts.filter { it.atWall in start..end }

/** Spoken outcome. Emission is not audibility. */
fun evidenceDescription(fact: TraceFact): String = when (fact) {
    is TraceFact.Output -> when (fact.kind) {
        OutputKind.EMITTED -> "Player-confirmed emitted"
        OutputKind.DEFERRED -> "Deferred"
        OutputKind.SKIPPED -> "Skipped"
        OutputKind.UNCERTAIN -> "Uncertain or unconfirmed"
    }

    is TraceFact.Recall -> if (fact.hasMemo) "Bookmark with audio" else "Bookmark"

    is TraceFact.Gap -> "Unknown interval"

    is TraceFact.Sleep -> "Sleep"

    is TraceFact.Practice -> "Practice"
}

/** Index of the fact whose anchor is within [slopPx] of [tapXPx], or null when none is that close. */
fun nearestFactIndex(
    facts: List<TraceFact>,
    tapXPx: Float,
    widthPx: Float,
    windowStart: Long,
    windowEnd: Long,
    slopPx: Float,
): Int? {
    if (facts.isEmpty() || widthPx <= 0f || windowEnd <= windowStart) return null
    val span = (windowEnd - windowStart).toFloat()
    var best: Int? = null
    var bestDistance = Float.MAX_VALUE
    facts.forEachIndexed { index, fact ->
        val x = ((fact.atWall - windowStart).toFloat() / span) * widthPx
        val distance = abs(x - tapXPx)
        if (distance <= slopPx && distance < bestDistance) {
            best = index
            bestDistance = distance
        }
    }
    return best
}
