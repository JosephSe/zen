package dev.zen.feature.sequences.ui.editor

import dev.zen.feature.sequences.domain.StageSpec

/**
 * The one field [new] changes in [old], for grouping Undo: edits of the same field in quick
 * succession (a stepper, a slider) are one step. `null` (a step of its own) when the kind, the number
 * of Repeat steps or several fields change, or for a switch such as the horizon whisper.
 */
internal fun specEditField(old: StageSpec, new: StageSpec): String? {
    val changed: List<String?> =
        when (old) {
            is StageSpec.Timed -> {
                val next = new as? StageSpec.Timed ?: return null
                listOf("duration".takeIf { old.duration != next.duration }, "wave".takeIf { old.wave != next.wave })
            }

            is StageSpec.Count -> {
                val next = new as? StageSpec.Count ?: return null
                if (old.autoCountFromWave != next.autoCountFromWave) return null
                listOf(
                    "target".takeIf { old.targetCount != next.targetCount },
                    "milestone".takeIf { old.milestoneEvery != next.milestoneEvery },
                    "refractory".takeIf { old.minIntervalMs != next.minIntervalMs },
                    "wave".takeIf { old.wave != next.wave },
                    "short".takeIf { old.shortCount != next.shortCount },
                    "deep".takeIf { old.deepCount != next.deepCount },
                )
            }

            is StageSpec.OpenHorizon -> {
                val next = new as? StageSpec.OpenHorizon ?: return null
                if (old.horizonBell != next.horizonBell) return null
                listOf("minimum".takeIf { old.minimumDuration != next.minimumDuration })
            }

            is StageSpec.Rounds -> {
                val next = new as? StageSpec.Rounds ?: return null
                if (old.steps.size != next.steps.size || old.stepBell != next.stepBell) return null
                old.steps.zip(next.steps).flatMapIndexed { i, (a, b) ->
                    listOf("step$i.name".takeIf { a.name != b.name }, "step$i.duration".takeIf { a.duration != b.duration })
                } + listOf("rounds".takeIf { old.rounds != next.rounds }, "rest".takeIf { old.restBetween != next.restBetween })
            }
        }
    return changed.filterNotNull().singleOrNull()
}
