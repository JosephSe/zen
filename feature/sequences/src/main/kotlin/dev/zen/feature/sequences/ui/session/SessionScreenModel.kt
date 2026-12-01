package dev.zen.feature.sequences.ui.session

import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.session.SessionPhase

/**
 * What the eyes-closed session screen draws (plan §4.5), resolved without Android so the
 * readout and ring rules are unit-tested. Paused states freeze every value in place.
 */
data class SessionScreenModel(
    val sequenceName: String,
    val phase: SessionPhase,
    /** 0-based; `-1` while preparing or finished. */
    val stageIndex: Int,
    val stageCount: Int,
    /** Blank → "Stage N". */
    val stageName: String,
    val isPaused: Boolean,
    /** Countdown to the next boundary (prep, Timed, OpenHorizon before its minimum). */
    val remainingMs: Long,
    /** Count-up past the OpenHorizon minimum. */
    val pastHorizonMs: Long,
    val minimumMs: Long,
    val currentCount: Int,
    val targetCount: Int,
    /** Inner ring: progress through the current prep or stage. */
    val stageProgress: Float,
    /** Thin outer ring over the known (Timed + OpenHorizon minimum) durations; `null` when nothing is known. */
    val sequenceProgress: Float?,
    val outcome: SessionOutcome?,
) {
    /** Screen taps and Volume Down count breaths only now (plan §4.5). */
    val acceptsCountTaps: Boolean get() = phase == SessionPhase.COUNT && !isPaused

    val isFinished: Boolean get() = phase == SessionPhase.FINISHED

    companion object {
        fun from(runtime: SessionRuntime, nowElapsed: Long): SessionScreenModel {
            val cursor = runtime.cursor
            val inStage = cursor as? RuntimeCursor.InStage
            val stage = inStage?.let { runtime.plan.stages[it.index] }
            val spec = stage?.spec
            val phase =
                when {
                    cursor == RuntimeCursor.Preparing -> SessionPhase.PREPARING
                    inStage == null || spec == null -> SessionPhase.FINISHED
                    spec is StageSpec.Timed -> SessionPhase.TIMED
                    spec is StageSpec.Count -> SessionPhase.COUNT
                    inStage.horizonReached -> SessionPhase.OPEN_PAST_HORIZON
                    else -> SessionPhase.OPEN_BEFORE_HORIZON
                }
            val active = SessionTimeline.activeElapsedInCursor(runtime, nowElapsed)
            // Resuming "now" is a no-op when running and shifts the boundary past the pause when paused.
            val boundary = SessionTimeline.nextBoundary(SessionTimeline.resume(runtime, nowElapsed))
            val remaining = boundary?.let { (it.atElapsed - nowElapsed).coerceAtLeast(0L) } ?: 0L
            val minimumMs = (spec as? StageSpec.OpenHorizon)?.minimumDuration?.inWholeMilliseconds ?: 0L
            val count = inStage?.currentCount ?: 0
            val target = (spec as? StageSpec.Count)?.targetCount ?: 0
            val stageProgress =
                when (phase) {
                    SessionPhase.PREPARING -> fraction(active, runtime.plan.prepMs)
                    SessionPhase.TIMED -> fraction(active, (spec as StageSpec.Timed).duration.inWholeMilliseconds)
                    SessionPhase.COUNT -> fraction(count.toLong(), target.toLong())
                    SessionPhase.OPEN_BEFORE_HORIZON -> fraction(active, minimumMs)
                    SessionPhase.OPEN_PAST_HORIZON, SessionPhase.FINISHED -> 1f
                }
            return SessionScreenModel(
                sequenceName = runtime.plan.sequenceName,
                phase = phase,
                stageIndex = inStage?.index ?: -1,
                stageCount = runtime.plan.stages.size,
                stageName = stage?.name.orEmpty(),
                isPaused = runtime.isPaused,
                remainingMs = if (phase == SessionPhase.OPEN_PAST_HORIZON) 0L else remaining,
                pastHorizonMs = if (phase == SessionPhase.OPEN_PAST_HORIZON) (active - minimumMs).coerceAtLeast(0L) else 0L,
                minimumMs = minimumMs,
                currentCount = count,
                targetCount = target,
                stageProgress = stageProgress,
                sequenceProgress = sequenceProgress(runtime, phase, inStage?.index, active),
                outcome = runtime.outcome,
            )
        }

        /** Known-duration progress: prep counts as 0, Count stages contribute nothing. */
        private fun sequenceProgress(runtime: SessionRuntime, phase: SessionPhase, index: Int?, activeMs: Long): Float? {
            val planned = runtime.plan.plannedMs
            if (planned <= 0L) return null
            if (phase == SessionPhase.FINISHED) return 1f
            if (index == null) return 0f
            val stages = runtime.plan.stages
            val before = stages.take(index).sumOf { knownMs(it.spec) }
            val current = activeMs.coerceAtMost(knownMs(stages[index].spec))
            return fraction(before + current, planned)
        }

        private fun knownMs(spec: StageSpec): Long = when (spec) {
            is StageSpec.Timed -> spec.duration.inWholeMilliseconds
            is StageSpec.OpenHorizon -> spec.minimumDuration.inWholeMilliseconds
            is StageSpec.Count -> 0L
            is StageSpec.Rounds -> spec.totalDuration.inWholeMilliseconds
        }

        private fun fraction(part: Long, whole: Long): Float = if (whole <= 0L) 1f else (part.toFloat() / whole).coerceIn(0f, 1f)
    }
}

/** How long the screen stays lit before the Zero-Photon veil falls (plan §4.1): 2 s in Count stages. */
fun veilDelayMs(phase: SessionPhase, dimAfterSeconds: Int): Long = if (phase == SessionPhase.COUNT) COUNT_VEIL_DELAY_MS else dimAfterSeconds.coerceAtLeast(MIN_DIM_AFTER_SECONDS) * 1_000L

private const val COUNT_VEIL_DELAY_MS = 2_000L
private const val MIN_DIM_AFTER_SECONDS = 2
