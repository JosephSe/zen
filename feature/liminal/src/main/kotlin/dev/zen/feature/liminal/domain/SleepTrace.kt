package dev.zen.feature.liminal.domain

/**
 * One aligned sleep band on a night trace (plan 0004 §3.7, U4.2).
 *
 * [UNKNOWN] is generic or unspecified sleep, or an unresolved contradiction. It is never drawn as
 * [LIGHT]. A missing interval is a gap: no band is emitted for it.
 */
enum class SleepBandKind {
    AWAKE,
    REM,
    LIGHT,
    DEEP,
    UNKNOWN,
}

data class SleepBand(
    val startWall: Long,
    val endWall: Long,
    val kind: SleepBandKind,
)

/**
 * Sleep intervals clipped to one night after origin selection (plan 0004 §6.5).
 *
 * [needsChoice] means two or more data origins overlap the window and the owner has not picked one.
 * No spliced trace is invented in that case.
 */
data class AssembledSleep(
    val bands: List<SleepBand>,
    val origins: List<String>,
    val selectedOriginId: String?,
    val needsChoice: Boolean,
) {
    companion object {
        val EMPTY = AssembledSleep(emptyList(), emptyList(), null, false)
    }
}

/**
 * Selects one Health Connect origin, drops older copies of the same record, and leaves gaps empty.
 * Generic [SleepStage.SLEEPING] and [SleepStage.UNKNOWN] become [SleepBandKind.UNKNOWN].
 */
object SleepTraceAssembler {
    fun assemble(
        intervals: List<SleepStageInterval>,
        windowStart: Long,
        windowEnd: Long,
        preferredOriginId: String? = null,
    ): AssembledSleep {
        if (windowEnd <= windowStart) return AssembledSleep.EMPTY
        val clipped = intervals.mapNotNull { clip(it, windowStart, windowEnd) }
        if (clipped.isEmpty()) return AssembledSleep.EMPTY
        val origins = clipped.mapNotNull { it.originId?.takeIf(String::isNotEmpty) }.distinct()
        val preferredUsable = preferredOriginId?.takeIf { id -> clipped.any { it.originId == id } }
        if (preferredUsable == null && origins.size > 1) {
            return AssembledSleep(emptyList(), origins, null, needsChoice = true)
        }
        val selected = preferredUsable ?: origins.singleOrNull()
        val chosen = if (selected == null) clipped else clipped.filter { it.originId == selected }
        return AssembledSleep(sweep(dedupe(chosen), windowStart, windowEnd), origins, selected, needsChoice = false)
    }

    /** Maps a platform stage onto a band. Generic sleep is unknown, not light. */
    fun kindOf(stage: SleepStage): SleepBandKind = when (stage) {
        SleepStage.AWAKE -> SleepBandKind.AWAKE
        SleepStage.REM -> SleepBandKind.REM
        SleepStage.LIGHT -> SleepBandKind.LIGHT
        SleepStage.DEEP -> SleepBandKind.DEEP
        SleepStage.SLEEPING, SleepStage.UNKNOWN -> SleepBandKind.UNKNOWN
    }

    private fun clip(interval: SleepStageInterval, start: Long, end: Long): SleepStageInterval? {
        val from = maxOf(interval.startWall, start)
        val to = minOf(interval.endWall, end)
        if (to <= from) return null
        return interval.copy(startWall = from, endWall = to)
    }

    /**
     * A session record shares one id across its stages. Keep every stage of the newest copy and
     * drop the older copy of that same origin + record id.
     */
    private fun dedupe(intervals: List<SleepStageInterval>): List<SleepStageInterval> {
        val newest = HashMap<Pair<String, String>, Long>()
        intervals.forEach { interval ->
            val recordId = interval.recordId?.takeIf { it.isNotEmpty() } ?: return@forEach
            val origin = interval.originId.orEmpty()
            val modified = interval.modifiedAtWall ?: Long.MIN_VALUE
            val key = origin to recordId
            val prior = newest[key]
            if (prior == null || modified > prior) newest[key] = modified
        }
        return intervals.filter { interval ->
            val recordId = interval.recordId?.takeIf { it.isNotEmpty() } ?: return@filter true
            val modified = interval.modifiedAtWall ?: Long.MIN_VALUE
            modified == newest[interval.originId.orEmpty() to recordId]
        }
    }

    private fun sweep(intervals: List<SleepStageInterval>, windowStart: Long, windowEnd: Long): List<SleepBand> {
        if (intervals.isEmpty()) return emptyList()
        val points =
            intervals
                .flatMap { listOf(it.startWall, it.endWall) }
                .filter { it in windowStart..windowEnd }
                .distinct()
                .sorted()
        val bands = mutableListOf<SleepBand>()
        for (index in 0 until points.lastIndex) {
            val from = points[index]
            val to = points[index + 1]
            if (to <= from) continue
            val covering = intervals.filter { it.startWall <= from && it.endWall >= to }
            if (covering.isEmpty()) continue
            val kinds = covering.map { kindOf(it.stage) }.toSet()
            val kind = if (kinds.size == 1) kinds.single() else SleepBandKind.UNKNOWN
            val previous = bands.lastOrNull()
            if (previous != null && previous.kind == kind && previous.endWall == from) {
                bands[bands.lastIndex] = previous.copy(endWall = to)
            } else {
                bands += SleepBand(from, to, kind)
            }
        }
        return bands
    }
}
