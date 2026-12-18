package dev.zen.feature.sequences.domain

import dev.zen.core.common.FitRounds
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration

/** The rounds approved for one sequence. Another sequence cannot take them. */
data class ApprovedFit(
    val sequenceId: Long,
    val stageId: Long,
    val rounds: Int,
    val saved: Int,
    val usedMs: Long,
    val spareMs: Long,
)

/**
 * One approved fit for the next sit of [ApprovedFit.sequenceId].
 * [take] leaves the fit in place when a different sequence starts.
 */
object RunPlan {
    private val approved = AtomicReference<ApprovedFit?>(null)

    fun arm(fit: ApprovedFit) {
        approved.set(fit.takeIf { it.rounds >= 1 && it.sequenceId > 0L })
    }

    fun peek(sequenceId: Long): ApprovedFit? = approved.get()?.takeIf { it.sequenceId == sequenceId }

    fun clear() {
        approved.set(null)
    }

    fun take(sequenceId: Long): Map<Long, Int> {
        val current = approved.get() ?: return emptyMap()
        if (current.sequenceId != sequenceId) return emptyMap()
        return if (approved.compareAndSet(current, null)) mapOf(current.stageId to current.rounds) else emptyMap()
    }
}

/** Whole rounds that fit a budget after depth scaling. The saved sequence is not changed. */
object SitFit {
    fun preview(sequence: MeditationSequence, depth: SadhanaDepth, budget: Duration): FitRounds.Fit? {
        val scaled = SadhanaScaler.scale(sequence, depth)
        val blocks = scaled.stages.map { it.spec }.filterIsInstance<StageSpec.Rounds>()
        if (blocks.size != 1) return null
        val block = blocks.single()
        val others = scaled.stages.map { it.spec }.filter { it !is StageSpec.Rounds }
        if (others.any { it !is StageSpec.Timed } || block.steps.isEmpty()) return null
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

/** Remembered inter-bead quartile offered to one sequence's WaveSculptor. */
object CadenceTransfer {
    data class Offer(val sequenceId: Long, val finalQuarterMs: Long)

    private val offer = AtomicReference<Offer?>(null)

    fun offer(sequenceId: Long, ms: Long) {
        if (sequenceId <= 0L) return
        offer.set(Offer(sequenceId, ms.coerceAtLeast(0L)))
    }

    fun peek(sequenceId: Long): Long? = offer.get()?.takeIf { it.sequenceId == sequenceId }?.finalQuarterMs

    fun clear(sequenceId: Long) {
        val current = offer.get() ?: return
        if (current.sequenceId == sequenceId) offer.compareAndSet(current, null)
    }
}
