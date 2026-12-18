package dev.zen.feature.sequences.domain

import dev.zen.core.common.BlindInputAction
import dev.zen.core.common.BlindInputEvent
import dev.zen.core.common.BlindInputMode
import dev.zen.core.common.BlindInputReducer
import kotlin.time.Duration.Companion.seconds

/**
 * An isolated crossing. It owns a [SessionTimeline] and a [BlindInputReducer] and writes nothing.
 */
class CrossingPractice(
    val from: StageSpec,
    val to: StageSpec,
    val bellId: String,
) {
    val kind: Kind = when {
        from is StageSpec.Count && to is StageSpec.Timed -> Kind.COUNT_INTO_TIMED
        from is StageSpec.Timed && to is StageSpec.Count -> Kind.TIMED_INTO_COUNT
        else -> Kind.UNSUPPORTED
    }

    private val reducer = BlindInputReducer(
        if (kind == Kind.COUNT_INTO_TIMED) BlindInputMode.COUNT_SIT else BlindInputMode.OTHER_SIT,
    )
    private var runtime: SessionRuntime? = null
    var explanation: String? = null
        private set
    var finished: Boolean = kind == Kind.UNSUPPORTED
        private set

    init {
        if (kind != Kind.UNSUPPORTED) {
            val first = stage(1, from)
            val second = stage(2, to)
            val plan = SessionPlan(
                sequenceId = SequenceId(1),
                sequenceName = "Practice",
                stages = listOf(first, second),
                prepDuration = kotlin.time.Duration.ZERO,
                startBell = null,
                finalBell = Bell(bellId),
            )
            var started = SessionTimeline.start(plan, 0L, 0L).runtime
            if (kind == Kind.COUNT_INTO_TIMED) {
                val count = from as StageSpec.Count
                val cursor = started.cursor as RuntimeCursor.InStage
                started = started.copy(cursor = cursor.copy(currentCount = (count.targetCount - 1).coerceAtLeast(0)))
            } else {
                started = started.copy(cursorStartedElapsed = -2_000L)
            }
            runtime = started
        } else {
            explanation = "This join is not a count crossing."
        }
    }

    fun dispatch(event: BlindInputEvent, now: Long): Boolean {
        if (finished) return true
        if (now >= 20_000L) return finish("Twenty seconds passed. Practice stopped.")
        val action = reducer.dispatch(event)
        val current = runtime ?: return true
        if (kind == Kind.COUNT_INTO_TIMED && action == BlindInputAction.COUNT_TAP) {
            val tap = SessionTimeline.recordTap(current, now)
            runtime = tap.runtime
            if (tap.feedback == TapFeedback.StageComplete) {
                return finish("Your tap finished the mala. Nothing else is needed.")
            }
            if (tap.feedback == null) {
                explanation = "That contact was not accepted as a count."
            }
        }
        if (kind == Kind.TIMED_INTO_COUNT) {
            val advanced = SessionTimeline.advanceDueTransitions(current, now)
            runtime = advanced.runtime
            val cursor = advanced.runtime.cursor
            if (cursor is RuntimeCursor.InStage && cursor.index > 0) {
                reducer.configure(BlindInputMode.COUNT_SIT, voiceEnabled = false, uptimeMs = now)
                if (action == BlindInputAction.COUNT_TAP) {
                    return finish("That tap started the next count.")
                }
            }
        }
        return false
    }

    fun tick(now: Long): Boolean {
        if (finished) return true
        if (now >= 20_000L) return finish("Twenty seconds passed. Practice stopped.")
        if (kind != Kind.TIMED_INTO_COUNT) return false
        val current = runtime ?: return true
        val advanced = SessionTimeline.advanceDueTransitions(current, now)
        runtime = advanced.runtime
        val cursor = advanced.runtime.cursor
        if (cursor is RuntimeCursor.InStage && cursor.index > 0) {
            return finish("Two seconds of the timed stage passed. The next tap would start the count.")
        }
        return false
    }

    fun cancel(reason: String) {
        if (!finished) finish(reason)
    }

    private fun finish(text: String): Boolean {
        finished = true
        explanation = text
        return true
    }

    private fun stage(id: Long, spec: StageSpec): Stage {
        val playable = when (spec) {
            is StageSpec.Count -> spec.copy(minIntervalMs = 0L, targetCount = spec.targetCount.coerceAtLeast(1))
            is StageSpec.Timed -> spec.copy(duration = 4.seconds)
            else -> spec
        }
        return Stage(StageId(id), "Stage", playable, Bell(bellId))
    }

    enum class Kind { COUNT_INTO_TIMED, TIMED_INTO_COUNT, UNSUPPORTED }
}
