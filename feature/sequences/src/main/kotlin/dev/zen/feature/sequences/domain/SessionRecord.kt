package dev.zen.feature.sequences.domain

/**
 * One finished sit as Summary and History show it: built from the live [SessionRuntime] right
 * after it ends, or from a `session_log` row.
 */
data class SessionRecord(
    /** `session_log.id`; `0` for a record built from the live runtime. */
    val id: Long,
    /** `null` when the sequence was deleted (`ON DELETE SET NULL`). */
    val sequenceId: SequenceId?,
    val sequenceName: String,
    val startedWall: Long,
    val endedWall: Long,
    val outcome: SessionOutcome,
    val meditatedMs: Long,
    val plannedMs: Long,
    val totalBreathsCounted: Int,
    val stagesPlanned: Int,
    val stagesCompleted: Int,
    val stagesSkipped: Int,
)

/** Record for a finished runtime ([SessionRuntime.isFinished]). */
fun SessionRuntime.toRecord(endedWall: Long): SessionRecord = SessionRecord(
    id = 0L,
    sequenceId = plan.sequenceId.takeIf { it.value > 0L },
    sequenceName = plan.sequenceName,
    startedWall = startedWall,
    endedWall = endedWall,
    outcome = outcome ?: SessionOutcome.ENDED_EARLY,
    meditatedMs = accumulatedMeditatedMs,
    plannedMs = plan.plannedMs,
    totalBreathsCounted = totalBreathsCounted,
    stagesPlanned = plan.stages.size,
    stagesCompleted = completedStages.size,
    stagesSkipped = skippedStages.size,
)
