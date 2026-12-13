package dev.zen.core.common

import kotlin.math.min
import kotlin.math.roundToLong

/** The four parts of one spinal breath cycle (plan 0003 §1.2), in playing order. */
enum class WavePhase {
    INHALE,
    CROWN_HOLD,
    EXHALE,
    ROOT_HOLD,
}

/**
 * Base timing of the Organic Pranic Wave. Shared by the PCM synthesizer (`core/audio`) and the
 * session timeline (`feature/sequences`), so the tone and `autoCountFromWave` never disagree.
 */
data class PranicWaveTiming(
    val inhaleMs: Long,
    val crownHoldMs: Long,
    val exhaleMs: Long,
    val rootHoldMs: Long,
    val lengtheningPctPerSixCycles: Float,
    val maxScaleFactor: Float,
) {
    init {
        require(inhaleMs >= 0 && crownHoldMs >= 0 && exhaleMs >= 0 && rootHoldMs >= 0) { "Phase durations must be >= 0" }
        require(inhaleMs + crownHoldMs + exhaleMs + rootHoldMs > 0) { "A wave cycle needs a positive duration" }
    }

    val baseCycleMs: Long get() = inhaleMs + crownHoldMs + exhaleMs + rootHoldMs

    fun baseMs(phase: WavePhase): Long = when (phase) {
        WavePhase.INHALE -> inhaleMs
        WavePhase.CROWN_HOLD -> crownHoldMs
        WavePhase.EXHALE -> exhaleMs
        WavePhase.ROOT_HOLD -> rootHoldMs
    }
}

/** Where a wave stands [phaseElapsedMs] into a [phaseDurationMs]-long [phase] of 0-indexed [cycle]. */
data class WavePosition(
    val cycle: Int,
    val phase: WavePhase,
    val phaseElapsedMs: Long,
    val phaseDurationMs: Long,
) {
    /** `0..1` within the phase. */
    val progress: Float get() = if (phaseDurationMs <= 0L) 1f else phaseElapsedMs.toFloat() / phaseDurationMs
}

/**
 * Pure breath-slowing math. Cycle `k` is stretched by
 * `min(maxScaleFactor, 1 + (k / 6) * lengtheningPct / 100)` (integer `k / 6`), so the breath
 * lengthens in gentle steps every six cycles and never beyond the cap.
 */
object PranicWaveMath {
    const val CYCLES_PER_STEP = 6

    fun scaleFor(timing: PranicWaveTiming, cycle: Int): Float {
        require(cycle >= 0) { "cycle must be >= 0" }
        return min(timing.maxScaleFactor, 1f + (cycle / CYCLES_PER_STEP) * (timing.lengtheningPctPerSixCycles / 100f))
    }

    fun phaseDurationMs(timing: PranicWaveTiming, cycle: Int, phase: WavePhase): Long = (timing.baseMs(phase) * scaleFor(timing, cycle).toDouble()).roundToLong()

    /** Durations of cycle [cycle] in [WavePhase] order. */
    fun phaseDurationsMs(timing: PranicWaveTiming, cycle: Int): List<Long> = WavePhase.entries.map { phaseDurationMs(timing, cycle, it) }

    fun cycleDurationMs(timing: PranicWaveTiming, cycle: Int): Long = WavePhase.entries.sumOf { phaseDurationMs(timing, cycle, it) }

    /** Wave-time at which cycle [cycle] begins. */
    fun cycleStartMs(timing: PranicWaveTiming, cycle: Int): Long {
        require(cycle >= 0) { "cycle must be >= 0" }
        var start = 0L
        var k = 0
        while (k < cycle) {
            // Cycles within one block of six share a scale, so whole blocks are summed at once.
            val blockEnd = min(cycle, (k / CYCLES_PER_STEP + 1) * CYCLES_PER_STEP)
            start += cycleDurationMs(timing, k) * (blockEnd - k)
            k = blockEnd
        }
        return start
    }

    /** Wave-time at which cycle [cycle] completes (the next cycle's start). */
    fun cycleEndMs(timing: PranicWaveTiming, cycle: Int): Long = cycleStartMs(timing, cycle + 1)

    /** Whole cycles finished by [elapsedMs] (a cycle ending exactly at [elapsedMs] counts). */
    fun completedCycles(timing: PranicWaveTiming, elapsedMs: Long): Int = positionAt(timing, elapsedMs).cycle

    /** Phase and progress [elapsedMs] into the wave; zero-length holds are skipped. */
    fun positionAt(timing: PranicWaveTiming, elapsedMs: Long): WavePosition {
        var remaining = elapsedMs.coerceAtLeast(0L)
        var cycle = 0
        while (true) {
            // Skip whole blocks of identical cycles before walking phases.
            val blockLeft = CYCLES_PER_STEP - cycle % CYCLES_PER_STEP
            val cycleMs = cycleDurationMs(timing, cycle)
            val wholeCycles = min(blockLeft.toLong(), remaining / cycleMs).toInt()
            if (wholeCycles > 0) {
                remaining -= wholeCycles * cycleMs
                cycle += wholeCycles
                continue
            }
            for (phase in WavePhase.entries) {
                val duration = phaseDurationMs(timing, cycle, phase)
                if (remaining < duration) return WavePosition(cycle, phase, remaining, duration)
                remaining -= duration
            }
            error("unreachable: remaining < cycle duration")
        }
    }
}
