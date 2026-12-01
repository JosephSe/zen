package dev.zen.feature.liminal.domain

/** One daytime/evening sit read from `session_log`. */
data class PracticeSit(
    val startedWall: Long,
    val endedWall: Long,
    val meditatedSeconds: Int,
    /** Zero-Look Mala beads counted; `0` for sits without a Count stage. */
    val breaths: Int,
)

/** Morning outcomes of a group of nights. */
data class OutcomeRates(
    val nights: Int = 0,
    /** Nights tagged OBE exit, vibrations or lucid dream. */
    val breakthrough: Int = 0,
    val obeExit: Int = 0,
    val vibrations: Int = 0,
    val lucid: Int = 0,
    /** Nights with at least one bookmark. */
    val bookmarkedNights: Int = 0,
    val bookmarks: Int = 0,
) {
    /** [count] as a percentage of [nights]; `null` without nights. */
    fun rate(count: Int): Float? = if (nights == 0) null else count * 100f / nights
}

data class PracticeInsights(
    /** Nights with a sit in the 8 hours before. */
    val withSadhana: OutcomeRates,
    val withoutSadhana: OutcomeRates,
    /** Median minutes sat before OBE-exit nights; `null` without such nights. */
    val obeMedianSitMinutes: Int?,
    /** Median Mala count before OBE-exit nights (counted sits only). */
    val obeMedianBreaths: Int?,
    val sweetSpots: Int,
    /** Median sweet-spot chime time after lights-out. */
    val sweetSpotOffsetMs: Long?,
    /** Median sweet-spot chime level. */
    val sweetSpotLevelDb: Float?,
)

/**
 * Pure Sadhana ↔ Liminal correlation (plan 0003 §4.1): pairs each night with the sits that ended in
 * the 8 hours before it, and compares the morning outcomes of nights with and without one.
 */
object PracticeCorrelationAnalyzer {
    const val LOOKBACK_MS = 8 * 60 * 60_000L

    /** Shorter sits (a quick test, an abandoned start) are not practice. */
    const val MIN_SIT_SECONDS = 5 * 60

    private val BREAKTHROUGH = setOf(NightTag.OBE_EXIT, NightTag.VIBRATIONS, NightTag.LUCID_DREAM)

    fun sitsBefore(night: NightRecord, sits: List<PracticeSit>): List<PracticeSit> = sits.filter { sit ->
        sit.meditatedSeconds >= MIN_SIT_SECONDS && sit.endedWall <= night.startedWall && sit.endedWall >= night.startedWall - LOOKBACK_MS
    }

    /** [nights] need their events for the sweet spots. */
    fun analyze(nights: List<NightRecord>, sits: List<PracticeSit>): PracticeInsights {
        val paired = nights.map { it to sitsBefore(it, sits) }
        val obeSits = paired.filter { (night, before) -> NightTag.OBE_EXIT in night.tags && before.isNotEmpty() }.map { it.second }
        val spots = nights.flatMap { night -> SweetSpots.find(night.events).map { night to it } }
        return PracticeInsights(
            withSadhana = rates(paired.filter { it.second.isNotEmpty() }.map { it.first }),
            withoutSadhana = rates(paired.filter { it.second.isEmpty() }.map { it.first }),
            obeMedianSitMinutes = median(obeSits.map { before -> before.sumOf { it.meditatedSeconds }.toLong() })?.let { (it / 60).toInt() },
            obeMedianBreaths = median(obeSits.map { before -> before.sumOf { it.breaths }.toLong() }.filter { it > 0 })?.toInt(),
            sweetSpots = spots.size,
            sweetSpotOffsetMs = median(spots.map { (night, spot) -> spot.cue.atWall - night.lightsOutWall }),
            sweetSpotLevelDb = medianFloat(spots.mapNotNull { it.second.cue.levelDb }),
        )
    }

    /** Middle value; the mean of the middle two for an even count. */
    fun median(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    private fun medianFloat(values: List<Float>): Float? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
    }

    private fun rates(nights: List<NightRecord>) = OutcomeRates(
        nights = nights.size,
        breakthrough = nights.count { night -> night.tags.any { it in BREAKTHROUGH } },
        obeExit = nights.count { NightTag.OBE_EXIT in it.tags },
        vibrations = nights.count { NightTag.VIBRATIONS in it.tags },
        lucid = nights.count { NightTag.LUCID_DREAM in it.tags },
        bookmarkedNights = nights.count { it.bookmarksCount > 0 },
        bookmarks = nights.sumOf { it.bookmarksCount },
    )
}
