package dev.zen.feature.sequences.domain

import dev.zen.core.common.FitRounds
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration

/**
 * One approved fit for the next sit only. [take] clears it, including when the start is refused,
 * so a failed arm cannot reuse a plan the person did not approve again.
 */
object RunPlan {
    private val caps = AtomicReference<Map<Long, Int>>(emptyMap())

    fun arm(roundsByStageId: Map<Long, Int>) {
        caps.set(roundsByStageId.filterValues { it >= 1 })
    }

    fun take(): Map<Long, Int> = caps.getAndSet(emptyMap())
}

/** Whole rounds that fit a budget after depth scaling. The saved sequence is not changed. */
object SitFit {
    fun preview(sequence: MeditationSequence, depth: SadhanaDepth, budget: Duration): FitRounds.Fit? {
        val scaled = SadhanaScaler.scale(sequence, depth)
        val blocks = scaled.stages.map { it.spec }.filterIsInstance<StageSpec.Rounds>()
        if (blocks.size != 1) return null
        val block = blocks.single()
        val others = scaled.stages.map { it.spec }.filter { it !is StageSpec.Rounds }
        if (others.any { it is StageSpec.Count || it is StageSpec.OpenHorizon }) return null
        val fixed = scaled.prepDuration + others.filterIsInstance<StageSpec.Timed>().fold(Duration.ZERO) { acc, spec -> acc + spec.duration }
        return FitRounds.select(
            fixedMs = fixed.inWholeMilliseconds,
            roundMs = block.roundDuration.inWholeMilliseconds,
            breakMs = block.restBetween.inWholeMilliseconds,
            saved = block.rounds,
            budgetMs = budget.inWholeMilliseconds,
        )
    }
}

/** Remembered inter-bead quartile offered to WaveSculptor. Cleared when applied. */
object CadenceTransfer {
    @Volatile var finalQuarterMs: Long? = null
        private set

    fun offer(ms: Long) {
        finalQuarterMs = ms.coerceAtLeast(0L)
    }

    fun peek(): Long? = finalQuarterMs

    fun clear() {
        finalQuarterMs = null
    }
}
