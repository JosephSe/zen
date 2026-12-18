package dev.zen.feature.sequences.ui.session

import dev.zen.core.designsystem.component.WaveSculptorMath
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.InputAuthority
import dev.zen.feature.sequences.domain.RoundsExpander
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.authority
import dev.zen.feature.sequences.domain.groundStatus
import dev.zen.feature.sequences.domain.toTiming
import dev.zen.feature.sequences.domain.waveConfig
import dev.zen.feature.sequences.session.SessionPhase

/**
 * What the eyes-closed session screen draws (plan §4.5, plan 0004 §3.4, U2.2), resolved without
 * Android so the readout, aperture, Repeat lines, and monotonic wave phase are unit-tested.
 * Paused states freeze every value in place.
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
    /** Stage progress (`0..1`), used by the 120° Timed arc, OpenHorizon minimum, or Repeat step notch. */
    val stageProgress: Float,
    /** Retained for pure domain compatibility; SessionAperture no longer draws an outer dual ring. */
    val sequenceProgress: Float?,
    val outcome: SessionOutcome?,
    /**
     * Normalized `0..1` position within the active Pranic Wave glide (0 = root 144 Hz, 1 = crown 216 Hz),
     * read from the exact same monotonic [PranicWaveMath] phase used by audio and haptics, or `null`
     * when the current stage has no wave.
     */
    val waveElevation: Float? = null,
    /** Parsed Repeat step name (e.g., `"Nabhi"` or `"Break"`) when playing an unrolled Repeat block. */
    val repeatStepName: String? = null,
    /** Parsed Repeat round line (e.g., `"Round 2 of 3"`) when playing an unrolled Repeat block. */
    val repeatRoundLabel: String? = null,
    val arriving: Boolean = false,
    val groundStatus: String? = null,
    val waveOnly: Boolean = false,
) {
    /** Screen taps and Volume Down count breaths only now (plan §4.5). */
    val acceptsCountTaps: Boolean get() = phase == SessionPhase.COUNT && !isPaused && !waveOnly

    val isFinished: Boolean get() = phase == SessionPhase.FINISHED

    val isRepeatStage: Boolean get() = repeatStepName != null && repeatRoundLabel != null

    companion object {
        private val REPEAT_SUFFIX_REGEX = Regex("""^(.+)\s+(\d+)/(\d+)$""")

        fun from(runtime: SessionRuntime, nowElapsed: Long): SessionScreenModel {
            val cursor = runtime.cursor
            val inStage = cursor as? RuntimeCursor.InStage
            val stage = inStage?.let { runtime.plan.stages[it.index] }
            val spec = stage?.spec
            val phase =
                when {
                    cursor == RuntimeCursor.Preparing -> SessionPhase.PREPARING
                    cursor is RuntimeCursor.Tail -> SessionPhase.AFTERGLOW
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
                    SessionPhase.PREPARING -> fraction(active, if (runtime.arriving) ArrivalPreludePlan.DURATION else runtime.plan.prepMs)
                    SessionPhase.TIMED -> fraction(active, (spec as StageSpec.Timed).duration.inWholeMilliseconds)
                    SessionPhase.COUNT -> fraction(count.toLong(), target.toLong())
                    SessionPhase.OPEN_BEFORE_HORIZON -> fraction(active, minimumMs)
                    SessionPhase.OPEN_PAST_HORIZON, SessionPhase.FINISHED, SessionPhase.AFTERGLOW -> 1f
                }
            val waveElevation =
                SessionTimeline.activeWave(runtime)?.let { wave ->
                    WaveSculptorMath.elevationAt(wave.toTiming(), active)
                }
            val rawName = stage?.name.orEmpty()
            val (repeatStep, repeatRound) =
                if (phase == SessionPhase.TIMED) parseRepeatLabel(rawName) else (null to null)

            return SessionScreenModel(
                sequenceName = runtime.plan.sequenceName,
                arriving = runtime.arriving,
                groundStatus = runtime.groundStatus(),
                waveOnly = runtime.authority() == InputAuthority.WAVE_AUTO,
                phase = phase,
                stageIndex = inStage?.index ?: -1,
                stageCount = runtime.plan.stages.size,
                stageName = rawName,
                isPaused = runtime.isPaused,
                remainingMs = if (phase == SessionPhase.OPEN_PAST_HORIZON) 0L else remaining,
                pastHorizonMs = if (phase == SessionPhase.OPEN_PAST_HORIZON) (active - minimumMs).coerceAtLeast(0L) else 0L,
                minimumMs = minimumMs,
                currentCount = count,
                targetCount = target,
                stageProgress = stageProgress,
                sequenceProgress = sequenceProgress(runtime, phase, inStage?.index, active),
                outcome = runtime.outcome,
                waveElevation = waveElevation,
                repeatStepName = repeatStep,
                repeatRoundLabel = repeatRound,
            )
        }

        internal fun parseRepeatLabel(name: String): Pair<String?, String?> {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return null to null
            if (trimmed == RoundsExpander.BREAK_NAME) return RoundsExpander.BREAK_NAME to "Between rounds"
            val match = REPEAT_SUFFIX_REGEX.matchEntire(trimmed) ?: return null to null
            val step = match.groupValues[1].trim()
            val current = match.groupValues[2]
            val total = match.groupValues[3]
            return step to "Round $current of $total"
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
fun veilDelayMs(phase: SessionPhase, dimAfterSeconds: Int): Long = when (phase) {
    SessionPhase.COUNT -> COUNT_VEIL_DELAY_MS
    SessionPhase.AFTERGLOW -> 0L
    else -> dimAfterSeconds.coerceAtLeast(MIN_DIM_AFTER_SECONDS) * 1_000L
}

private const val COUNT_VEIL_DELAY_MS = 2_000L
private const val MIN_DIM_AFTER_SECONDS = 2
