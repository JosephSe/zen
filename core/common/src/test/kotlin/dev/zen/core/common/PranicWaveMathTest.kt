package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PranicWaveMathTest {
    private val defaults =
        PranicWaveTiming(
            inhaleMs = 10_000L,
            crownHoldMs = 2_000L,
            exhaleMs = 10_000L,
            rootHoldMs = 1_000L,
            lengtheningPctPerSixCycles = 2f,
            maxScaleFactor = 1.30f,
        )

    @Test
    fun scale_staysFlatWithinEachBlockOfSixCycles() {
        (0..5).forEach { assertThat(PranicWaveMath.scaleFor(defaults, it)).isEqualTo(1f) }
        (6..11).forEach { assertThat(PranicWaveMath.scaleFor(defaults, it)).isWithin(1e-6f).of(1.02f) }
        assertThat(PranicWaveMath.scaleFor(defaults, 12)).isWithin(1e-6f).of(1.04f)
        assertThat(PranicWaveMath.scaleFor(defaults, 17)).isWithin(1e-6f).of(1.04f)
    }

    @Test
    fun scale_isCappedAtMaxScaleFactor() {
        val steep = defaults.copy(lengtheningPctPerSixCycles = 5f)
        assertThat(PranicWaveMath.scaleFor(steep, 30)).isWithin(1e-6f).of(1.25f)
        assertThat(PranicWaveMath.scaleFor(steep, 36)).isWithin(1e-6f).of(1.30f)
        assertThat(PranicWaveMath.scaleFor(steep, 42)).isEqualTo(1.30f)
        assertThat(PranicWaveMath.scaleFor(steep, 10_000)).isEqualTo(1.30f)
        assertThat(PranicWaveMath.cycleDurationMs(steep, 42)).isEqualTo(PranicWaveMath.cycleDurationMs(steep, 600))
    }

    @Test
    fun scale_zeroLengtheningKeepsEveryCycleIdentical() {
        val steady = defaults.copy(lengtheningPctPerSixCycles = 0f)
        assertThat(PranicWaveMath.scaleFor(steady, 600)).isEqualTo(1f)
        assertThat(PranicWaveMath.cycleStartMs(steady, 100)).isEqualTo(100 * 23_000L)
    }

    @Test
    fun phaseDurations_areScaledPerCycleAndRoundedToMs() {
        assertThat(PranicWaveMath.phaseDurationsMs(defaults, 0)).containsExactly(10_000L, 2_000L, 10_000L, 1_000L).inOrder()
        assertThat(PranicWaveMath.phaseDurationsMs(defaults, 6)).containsExactly(10_200L, 2_040L, 10_200L, 1_020L).inOrder()
        assertThat(PranicWaveMath.cycleDurationMs(defaults, 6)).isEqualTo(23_460L)
    }

    @Test
    fun cycleBoundaries_accumulateLengthenedCycles() {
        assertThat(PranicWaveMath.cycleStartMs(defaults, 0)).isEqualTo(0L)
        assertThat(PranicWaveMath.cycleEndMs(defaults, 0)).isEqualTo(23_000L)
        assertThat(PranicWaveMath.cycleStartMs(defaults, 6)).isEqualTo(138_000L)
        assertThat(PranicWaveMath.cycleStartMs(defaults, 7)).isEqualTo(138_000L + 23_460L)
        assertThat(PranicWaveMath.cycleStartMs(defaults, 12)).isEqualTo(138_000L + 6 * 23_460L)
    }

    @Test
    fun positionAt_walksThePhasesOfTheFirstCycle() {
        assertThat(PranicWaveMath.positionAt(defaults, 0L)).isEqualTo(WavePosition(0, WavePhase.INHALE, 0L, 10_000L))
        assertThat(PranicWaveMath.positionAt(defaults, 5_000L).progress).isWithin(1e-6f).of(0.5f)
        assertThat(PranicWaveMath.positionAt(defaults, 9_999L).phase).isEqualTo(WavePhase.INHALE)
        assertThat(PranicWaveMath.positionAt(defaults, 10_000L)).isEqualTo(WavePosition(0, WavePhase.CROWN_HOLD, 0L, 2_000L))
        assertThat(PranicWaveMath.positionAt(defaults, 11_999L).phase).isEqualTo(WavePhase.CROWN_HOLD)
        assertThat(PranicWaveMath.positionAt(defaults, 12_000L)).isEqualTo(WavePosition(0, WavePhase.EXHALE, 0L, 10_000L))
        assertThat(PranicWaveMath.positionAt(defaults, 22_000L)).isEqualTo(WavePosition(0, WavePhase.ROOT_HOLD, 0L, 1_000L))
        assertThat(PranicWaveMath.positionAt(defaults, 22_999L)).isEqualTo(WavePosition(0, WavePhase.ROOT_HOLD, 999L, 1_000L))
    }

    @Test
    fun positionAt_wrapsAroundIntoTheNextCycle() {
        assertThat(PranicWaveMath.positionAt(defaults, 23_000L)).isEqualTo(WavePosition(1, WavePhase.INHALE, 0L, 10_000L))
        assertThat(PranicWaveMath.positionAt(defaults, 138_000L)).isEqualTo(WavePosition(6, WavePhase.INHALE, 0L, 10_200L))
        assertThat(PranicWaveMath.positionAt(defaults, 138_000L + 10_200L)).isEqualTo(WavePosition(6, WavePhase.CROWN_HOLD, 0L, 2_040L))
    }

    @Test
    fun positionAt_skipsZeroLengthHolds() {
        val noHolds = defaults.copy(crownHoldMs = 0L, rootHoldMs = 0L)
        assertThat(PranicWaveMath.positionAt(noHolds, 10_000L)).isEqualTo(WavePosition(0, WavePhase.EXHALE, 0L, 10_000L))
        assertThat(PranicWaveMath.positionAt(noHolds, 20_000L)).isEqualTo(WavePosition(1, WavePhase.INHALE, 0L, 10_000L))
    }

    @Test
    fun completedCycles_countsOnlyFinishedCycles() {
        assertThat(PranicWaveMath.completedCycles(defaults, 0L)).isEqualTo(0)
        assertThat(PranicWaveMath.completedCycles(defaults, 22_999L)).isEqualTo(0)
        assertThat(PranicWaveMath.completedCycles(defaults, 23_000L)).isEqualTo(1)
        assertThat(PranicWaveMath.completedCycles(defaults, 138_000L + 23_459L)).isEqualTo(6)
        assertThat(PranicWaveMath.completedCycles(defaults, 138_000L + 23_460L)).isEqualTo(7)
    }

    @Test
    fun positionAt_negativeElapsedClampsToTheStart() {
        assertThat(PranicWaveMath.positionAt(defaults, -50L)).isEqualTo(WavePosition(0, WavePhase.INHALE, 0L, 10_000L))
    }
}
