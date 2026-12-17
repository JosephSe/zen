package dev.zen.wear

import com.google.common.truth.Truth.assertThat
import dev.zen.core.wrist.HrSample
import org.junit.Test

class ArrivalPulseTest {
    @Test fun comparesOnlyDistinctReadingsInTheFirstAndLastTwentySeconds() {
        val first = List(5) { HrSample(it * 1000L, 70f) }
        fun last(bpm: Float) = List(5) { HrSample(40000L + it * 1000, bpm) }
        assertThat(ArrivalPulse.compare(first + last(67f), 0)).isEqualTo("Pulse lower in this observation")
        assertThat(ArrivalPulse.compare(first + last(68f), 0)).isEqualTo("No clear change")
        assertThat(ArrivalPulse.compare(first + last(65f).drop(1) + HrSample(60000, 65f), 0)).isEqualTo(ArrivalPulse.UNKNOWN)
        assertThat(ArrivalPulse.compare(List(5) { first.first() } + last(60f), 0)).isEqualTo(ArrivalPulse.UNKNOWN)
    }
}
