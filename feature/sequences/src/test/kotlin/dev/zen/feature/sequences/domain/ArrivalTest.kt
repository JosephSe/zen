package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.RhythmPoint
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ArrivalTest {
    private fun signal(period: Long = 9000, noise: Double = 0.0) = List(2250) {
        val ms = it * 40L
        RhythmPoint(ms, 0.004 * sin(2 * PI * ms / period) + noise * sin(2 * PI * ms / 800) + ms * 1e-8, 0.0, 1.0)
    }

    @Test fun estimatesStableCyclesWithDrift() {
        for (period in listOf(4000L, 6000L, 9000L, 12000L, 15000L, 18500L, 19000L, 19500L, 20000L)) {
            val estimate = requireNotNull(ArrivalQualityGate.observed(signal(period), emptyList(), 1)) { "Rejected $period" }
            assertThat(abs(estimate.cycleMs - period)).isAtMost(period / 10)
        }
    }

    @Test fun rejectsRigidLowSnrAndMotion() {
        val points = signal()
        for (samples in listOf(
            points.map { it.copy(x = 0.0) },
            signal(noise = 0.01),
            signal(3000), signal(21000),
            points.map { if (it.ms < 30_000) it else it.copy(z = 1.2) },
            points.map { it.copy(x = it.x * 30) },
            points.map { if (it.ms < 30_000) it else it.copy(x = 0.3, z = 0.954) },
            points.reversed(),
            points.take(700),
        )) {
            assertThat(ArrivalQualityGate.observed(samples, emptyList(), 1)).isNull()
        }
    }

    @Test fun gapsAndInterruptionsInvalidateWindows() {
        val points = signal()
        val short = points.filterNot { it.ms in 8000L..8120L }
        assertThat(ArrivalQualityGate.observed(short, emptyList(), 1)?.coveragePct).isEqualTo(100)
        val gap = points.filterNot { it.ms in 8000L..9200L }
        assertThat(ArrivalQualityGate.observed(gap, emptyList(), 1)?.coveragePct).isLessThan(100)
        assertThat(ArrivalQualityGate.observed(gap, listOf(30000, 50000), 1)).isNull()
    }

    @Test fun fiveMarksUseMedianAndRetentionRequiresOptIn() {
        val taps = listOf(0L, 4000, 12000, 22000, 39000)
        val observation = requireNotNull(ArrivalQualityGate.marked(taps, 5))
        assertThat(observation.cycleMs).isEqualTo(9000)
        assertThat(ArrivalQualityGate.marked(taps.drop(1), 5)).isNull()
        assertThat(ArrivalQualityGate.marked(taps.reversed(), 5)).isNull()
        val plan = requireNotNull(ArrivalPreludePlan.create(9000, 0.4, WaveModality.HAPTIC))
        assertThat(plan.retained).isNull()
        assertThat(plan.wave).isEqualTo(PranicWaveConfig(3600, 0, 5400, 0, 0f, 1f, WaveModality.HAPTIC))
        assertThat(ArrivalPreludePlan.create(4000, 0.4, WaveModality.BOTH)).isNull()
        assertThat(ArrivalPreludePlan.create(20001, 0.5, WaveModality.BOTH)).isNull()
        val optedIn = plan.copy(retained = observation)
        assertThat(ArrivalPreludePlan.decode(optedIn.encode())).isEqualTo(optedIn)
    }
}
