package dev.zen.feature.sequences.session

import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.domain.StageSpec

enum class SessionPhase {
    PREPARING,
    TIMED,
    COUNT,
    OPEN_BEFORE_HORIZON,
    OPEN_PAST_HORIZON,
    FINISHED,
    AFTERGLOW,
}

/** `setUsesChronometer(true)` + `setWhen(whenWall)`; counts down to or up from [whenWall]. */
data class Chronometer(
    val whenWall: Long,
    val countDown: Boolean,
)

/**
 * Everything the ongoing notification shows (plan §6.4), resolved without Android so the
 * chronometer rules are unit-tested. A paused or Count state never uses a chronometer
 * (Android cannot freeze one in place).
 */
data class SessionNotificationModel(
    val sequenceName: String,
    val phase: SessionPhase,
    /** 0-based; `-1` while preparing. */
    val stageIndex: Int,
    val stageCount: Int,
    /** Blank → "Stage N". */
    val stageName: String,
    val isPaused: Boolean,
    val chronometer: Chronometer?,
    /** Remaining ms to the next boundary when paused (for "Paused · 07:32 left"). */
    val pausedRemainingMs: Long?,
    val currentCount: Int,
    val targetCount: Int,
    val outcome: SessionOutcome?,
    val meditatedMs: Long,
    val arriving: Boolean = false,
) {
    companion object {
        fun from(runtime: SessionRuntime, nowElapsed: Long, nowWall: Long): SessionNotificationModel {
            val cursor = runtime.cursor
            val stage = (cursor as? RuntimeCursor.InStage)?.let { runtime.plan.stages[it.index] }
            val phase =
                when {
                    cursor == RuntimeCursor.Preparing -> SessionPhase.PREPARING
                    cursor is RuntimeCursor.Tail -> SessionPhase.AFTERGLOW
                    cursor == RuntimeCursor.Finished || stage == null -> SessionPhase.FINISHED
                    stage.spec is StageSpec.Timed -> SessionPhase.TIMED
                    stage.spec is StageSpec.Count -> SessionPhase.COUNT
                    (cursor as RuntimeCursor.InStage).horizonReached -> SessionPhase.OPEN_PAST_HORIZON
                    else -> SessionPhase.OPEN_BEFORE_HORIZON
                }
            val countSpec = stage?.spec as? StageSpec.Count
            val chronometer =
                if (runtime.isPaused) {
                    null
                } else {
                    when (phase) {
                        SessionPhase.PREPARING, SessionPhase.TIMED, SessionPhase.OPEN_BEFORE_HORIZON ->
                            SessionTimeline.nextBoundary(runtime)?.let { Chronometer(nowWall + (it.atElapsed - nowElapsed), countDown = true) }

                        SessionPhase.OPEN_PAST_HORIZON ->
                            Chronometer(nowWall - SessionTimeline.activeElapsedInCursor(runtime, nowElapsed), countDown = false)

                        SessionPhase.COUNT, SessionPhase.FINISHED, SessionPhase.AFTERGLOW -> null
                    }
                }
            val pausedRemaining =
                if (runtime.isPaused) {
                    SessionTimeline.nextBoundary(SessionTimeline.resume(runtime, nowElapsed))?.let { (it.atElapsed - nowElapsed).coerceAtLeast(0L) }
                } else {
                    null
                }
            return SessionNotificationModel(
                sequenceName = runtime.plan.sequenceName,
                arriving = runtime.arriving,
                phase = phase,
                stageIndex = (cursor as? RuntimeCursor.InStage)?.index ?: -1,
                stageCount = runtime.plan.stages.size,
                stageName = stage?.name.orEmpty(),
                isPaused = runtime.isPaused,
                chronometer = chronometer,
                pausedRemainingMs = pausedRemaining,
                currentCount = (cursor as? RuntimeCursor.InStage)?.currentCount ?: 0,
                targetCount = countSpec?.targetCount ?: 0,
                outcome = runtime.outcome,
                meditatedMs = SessionTimeline.meditatedMs(runtime, nowElapsed),
            )
        }
    }
}
