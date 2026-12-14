package dev.zen.feature.liminal.domain

/**
 * One comparison question with visible denominators (plan 0004 §6.5, U4.3).
 *
 * [numerator] counts nights with a completed recall that also has words or a bookmark.
 * [denominator] counts nights whose recall was explicitly completed. [RecallStatus.UNKNOWN] and
 * [RecallStatus.LATER] are excluded from both and reported separately.
 */
data class CountFraction(
    val numerator: Int,
    val denominator: Int,
)

/**
 * Cue times compared with imported stage labels. This is not a perception or induction rate.
 *
 * [awakeLabelWithin3Min] counts only pulses whose next 3 minutes contain no gap. A missing Awake
 * label is not reported as "did not wake".
 */
data class RemOverlap(
    val inRem: Int,
    val knownStage: Int,
    val skipped: Int,
    val uncertainDelivery: Int,
    val unknownStage: Int,
    val awakeLabelWithin3Min: Int,
    val fullyCoveredFollowUp: Int,
)

data class ComparisonReport(
    val withEveningSit: CountFraction,
    val withoutEveningSit: CountFraction,
    val recallNotCompleted: Int,
    val noRecollectionReported: Int,
    val noBookmark: Int,
    val protocolMix: Map<LiminalMode, Int>,
    val excludedFromExperienceRate: Int,
    val rem: RemOverlap?,
    /** Earliest and latest night in the filtered set. Null when that set is empty. */
    val periodStartWall: Long? = null,
    val periodEndWall: Long? = null,
)

object ComparisonQuestions {
    const val AWAKE_FOLLOW_UP_MS = 3 * 60_000L

    fun recollections(
        nights: List<NightRecord>,
        sits: List<PracticeSit>,
        protocol: LiminalMode? = null,
        sleepByNightId: Map<Long, List<SleepBand>> = emptyMap(),
        sleepRead: Boolean = false,
    ): ComparisonReport {
        val filtered = nights.filter { protocol == null || it.mode == protocol }
        val completed = filtered.filter { it.recallStatus == RecallStatus.COMPLETE }
        val withSit = completed.filter { PracticeCorrelationAnalyzer.sitsBefore(it, sits).isNotEmpty() }
        val withoutSit = completed.filter { PracticeCorrelationAnalyzer.sitsBefore(it, sits).isEmpty() }
        return ComparisonReport(
            withEveningSit = fraction(withSit),
            withoutEveningSit = fraction(withoutSit),
            recallNotCompleted = filtered.count { it.recallStatus != RecallStatus.COMPLETE },
            noRecollectionReported = filtered.count(::noRecollection),
            noBookmark = filtered.count { it.bookmarksCount == 0 },
            protocolMix = filtered.groupingBy { it.mode }.eachCount(),
            excludedFromExperienceRate = filtered.count { it.recallStatus != RecallStatus.COMPLETE },
            rem = if (sleepRead) overlap(filtered, sleepByNightId) else null,
            periodStartWall = filtered.minOfOrNull { it.startedWall },
            periodEndWall = filtered.maxOfOrNull { it.endedWall },
        )
    }

    private fun fraction(nights: List<NightRecord>): CountFraction = CountFraction(
        numerator = nights.count(::recorded),
        denominator = nights.size,
    )

    private fun recorded(night: NightRecord): Boolean = night.recallStatus == RecallStatus.COMPLETE && (night.notes.isNotBlank() || night.bookmarksCount > 0)

    private fun noRecollection(night: NightRecord): Boolean = night.recallStatus == RecallStatus.COMPLETE && night.notes.isBlank() && night.bookmarksCount == 0

    private fun overlap(nights: List<NightRecord>, sleepByNightId: Map<Long, List<SleepBand>>): RemOverlap {
        var inRem = 0
        var knownStage = 0
        var skipped = 0
        var uncertain = 0
        var unknownStage = 0
        var awake = 0
        var followed = 0
        nights.forEach { night ->
            val trace = NightTraceBuilder.build(night, sits = emptyList())
            skipped += trace.outputs.count { it.kind == OutputKind.SKIPPED }
            uncertain += trace.uncertainOutputs
            val bands = sleepByNightId[night.id].orEmpty()
            val seen = HashSet<String>()
            trace.outputs.filter { it.kind == OutputKind.EMITTED }.forEach { mark ->
                if (!seen.add(mark.id)) return@forEach
                when (stageAt(bands, mark.atWall)) {
                    StageAt.REM -> {
                        inRem += 1
                        knownStage += 1
                    }

                    StageAt.KNOWN -> knownStage += 1

                    StageAt.UNKNOWN -> unknownStage += 1
                }
                val until = mark.atWall + AWAKE_FOLLOW_UP_MS
                if (covers(bands, mark.atWall, until)) {
                    followed += 1
                    if (bands.any { it.kind == SleepBandKind.AWAKE && it.startWall > mark.atWall && it.startWall <= until }) {
                        awake += 1
                    }
                }
            }
        }
        return RemOverlap(inRem, knownStage, skipped, uncertain, unknownStage, awake, followed)
    }

    private enum class StageAt { REM, KNOWN, UNKNOWN }

    private fun stageAt(bands: List<SleepBand>, atWall: Long): StageAt {
        val kinds = bands.filter { atWall >= it.startWall && atWall < it.endWall }.map { it.kind }.toSet()
        return when {
            kinds.isEmpty() || SleepBandKind.UNKNOWN in kinds -> StageAt.UNKNOWN
            kinds == setOf(SleepBandKind.REM) -> StageAt.REM
            kinds.size == 1 -> StageAt.KNOWN
            else -> StageAt.UNKNOWN
        }
    }

    /** True when known stage labels cover every instant of `[fromWall, toWall)`. Unknown is a gap. */
    internal fun covers(bands: List<SleepBand>, fromWall: Long, toWall: Long): Boolean {
        if (toWall <= fromWall) return true
        var cursor = fromWall
        bands
            .filter { it.kind != SleepBandKind.UNKNOWN && it.endWall > fromWall && it.startWall < toWall }
            .sortedBy { it.startWall }
            .forEach { band ->
                if (band.startWall > cursor) return false
                cursor = maxOf(cursor, band.endWall)
                if (cursor >= toWall) return true
            }
        return cursor >= toWall
    }
}
