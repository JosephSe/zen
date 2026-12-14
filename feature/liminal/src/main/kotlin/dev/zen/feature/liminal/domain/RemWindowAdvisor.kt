package dev.zen.feature.liminal.domain

/** Wearable sleep stages as Health Connect reports them (plan 0003 §4.2). */
enum class SleepStage { AWAKE, LIGHT, DEEP, REM, SLEEPING, UNKNOWN }

/** One stage interval on the wall clock, `[startWall, endWall)`. */
data class SleepStageInterval(
    val startWall: Long,
    val endWall: Long,
    val stage: SleepStage,
    /** Health Connect data-origin package, when the read supplied one. */
    val originId: String? = null,
    /** Session record id. Stages that belong to one session share it. */
    val recordId: String? = null,
    /** Newest copy of [recordId] wins. Null is older than any timestamp. */
    val modifiedAtWall: Long? = null,
)

/** Ghost Chimes that landed in wearable-recorded REM without waking the sleeper. */
data class RemHitRate(
    val hits: Int,
    val cues: Int,
) {
    /** `0..100`; `null` when no chime fell inside recorded sleep. */
    val pct: Float? get() = if (cues == 0) null else hits * 100f / cues

    operator fun plus(other: RemHitRate) = RemHitRate(hits + other.hits, cues + other.cues)

    companion object {
        val NONE = RemHitRate(0, 0)
    }
}

/** One Zen night with the wearable stages recorded around it. */
data class RemNight(
    val lightsOutWall: Long,
    val stages: List<SleepStageInterval>,
)

/** A silence gate tuned to the user's own late-REM onset. */
data class GateAdvice(
    /** Synced nights with a late-REM onset. */
    val nights: Int,
    /** Median late-REM onset after lights-out. */
    val medianOnsetMs: Long,
    /** Suggested silence gate (lights-out to the first Ghost Chime window). */
    val silenceGateMs: Long,
)

/**
 * Pure wearable REM analysis (plan 0003 §4.2): REM Hit Rate per night and a silence gate
 * recommendation from the median late-REM onset of the last synced nights.
 */
object RemWindowAdvisor {
    /** An awakening this soon after a chime means the chime woke the sleeper. */
    const val AWAKE_GRACE_MS = 3 * 60_000L

    const val MIN_NIGHTS = 5

    /** Late REM is searched from 3.5 h to 7.5 h after lights-out. */
    const val LATE_REM_FROM_MS = 210 * 60_000L
    const val LATE_REM_UNTIL_MS = 450 * 60_000L

    /** REM fragments closer than this are one block. */
    const val MERGE_GAP_MS = 2 * 60_000L

    /** A block shorter than this is noise, not a REM period. */
    const val MIN_REM_BLOCK_MS = 5 * 60_000L

    /** The first chime lands a little after the onset, once REM has settled. */
    const val LEAD_IN_MS = 5 * 60_000L

    const val MIN_GATE_MS = 180 * 60_000L
    const val MAX_GATE_MS = 420 * 60_000L
    private const val ROUND_MS = 5 * 60_000L

    /**
     * Chimes at [cueWalls] that fell inside a REM interval with no awakening starting within
     * [AWAKE_GRACE_MS] after them. Chimes outside the recorded sleep are not counted at all.
     */
    fun remHitRate(cueWalls: List<Long>, stages: List<SleepStageInterval>): RemHitRate {
        if (stages.isEmpty()) return RemHitRate.NONE
        val covered = cueWalls.filter { cue -> stages.any { cue >= it.startWall && cue < it.endWall } }
        val hits =
            covered.count { cue ->
                val inRem = stages.any { it.stage == SleepStage.REM && cue >= it.startWall && cue < it.endWall }
                val woke = stages.any { it.stage == SleepStage.AWAKE && it.startWall > cue && it.startWall <= cue + AWAKE_GRACE_MS }
                inRem && !woke
            }
        return RemHitRate(hits, covered.size)
    }

    /** Start of the first real REM block between 3.5 h and 7.5 h after [lightsOutWall], as an offset; `null` when none. */
    fun lateRemOnsetMs(lightsOutWall: Long, stages: List<SleepStageInterval>): Long? = remBlocks(stages)
        .map { (start, _) -> start - lightsOutWall }
        .firstOrNull { it in LATE_REM_FROM_MS..LATE_REM_UNTIL_MS }

    /**
     * The silence gate for the user's REM cycles: the median late-REM onset of [nights] plus
     * [LEAD_IN_MS], rounded to 5 min and kept in `3 h..7 h`. `null` below [MIN_NIGHTS] usable nights.
     */
    fun advise(nights: List<RemNight>): GateAdvice? {
        val onsets = nights.mapNotNull { lateRemOnsetMs(it.lightsOutWall, it.stages) }
        if (onsets.size < MIN_NIGHTS) return null
        val median = PracticeCorrelationAnalyzer.median(onsets) ?: return null
        val rounded = Math.round((median + LEAD_IN_MS).toDouble() / ROUND_MS) * ROUND_MS
        return GateAdvice(onsets.size, median, rounded.coerceIn(MIN_GATE_MS, MAX_GATE_MS))
    }

    /** Where a night's wearable stages are looked for: its start until it ends or late REM is over. */
    fun windowOf(night: NightRecord): Pair<Long, Long> = night.startedWall to maxOf(night.endedWall, night.lightsOutWall + LATE_REM_UNTIL_MS)

    /** The stages of [all] that overlap [night]'s window. */
    fun stagesFor(night: NightRecord, all: List<SleepStageInterval>): List<SleepStageInterval> {
        val (from, to) = windowOf(night)
        return all.filter { it.endWall > from && it.startWall < to }
    }

    /** REM Hit Rate of [night]'s Ghost Chimes (every pulse; wake bowls excluded). */
    fun hitRate(night: NightRecord, stages: List<SleepStageInterval>): RemHitRate = remHitRate(
        night.events.filter { it.kind == NightEventKind.GHOST_CUE_FIRED }.map { it.atWall },
        stages,
    )

    /** Merged REM blocks of at least [MIN_REM_BLOCK_MS], oldest first. */
    private fun remBlocks(stages: List<SleepStageInterval>): List<Pair<Long, Long>> {
        val blocks = mutableListOf<Pair<Long, Long>>()
        stages
            .filter { it.stage == SleepStage.REM && it.endWall > it.startWall }
            .sortedBy { it.startWall }
            .forEach { rem ->
                val last = blocks.lastOrNull()
                if (last != null && rem.startWall - last.second <= MERGE_GAP_MS) {
                    blocks[blocks.lastIndex] = last.first to maxOf(last.second, rem.endWall)
                } else {
                    blocks += rem.startWall to rem.endWall
                }
            }
        return blocks.filter { (start, end) -> end - start >= MIN_REM_BLOCK_MS }
    }
}
