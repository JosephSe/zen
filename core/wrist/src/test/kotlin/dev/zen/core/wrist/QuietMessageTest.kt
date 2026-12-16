package dev.zen.core.wrist

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QuietMessageTest {
    @Test
    fun onlyFreshCoveredPassiveDataAnnotates() {
        val points = (0..12).map { HrSample(20_000L + it * 10_000L, 70f) }
        fun check(samples: List<HrSample>, baseline: Float? = 75f, worn: Boolean = true) = PassiveSettling.evaluate(samples, 0, 150_000, baseline, worn)
        assertThat(check(points)).isEqualTo(PassiveEvidence.HR_SETTLING_PRESENT)
        assertThat(check(points, 73f)).isEqualTo(PassiveEvidence.WORN)
        assertThat(check(points, null)).isEqualTo(PassiveEvidence.WORN)
        assertThat(check(points.drop(1))).isEqualTo(PassiveEvidence.WORN)
        assertThat(check(points, worn = false)).isEqualTo(PassiveEvidence.UNKNOWN)
        assertThat(check(points.take(8))).isEqualTo(PassiveEvidence.UNKNOWN)
        assertThat(check(listOf(HrSample(-1, 60f), HrSample(150_001, 60f)))).isEqualTo(PassiveEvidence.UNKNOWN)
        assertThat(check(List(15) { points.last() })).isEqualTo(PassiveEvidence.WORN)
    }

    @Test
    fun malformedStaleAndSparseSummariesAreRejected() {
        val request = QuietMessage.Request("00000000-0000-0000-0000-000000000000:2", 2000)
        assertThat(QuietMessage.request(request.encode(), 7100)).isNull()
        assertThat(QuietMessage.request(request.encode(), 2100)).isEqualTo(request)
        val valid = QuietMessage.Result(request.id, 40_000, 160_000, 600, false)
        assertThat(QuietMessage.result(valid.encode())).isEqualTo(valid)
        assertThat(QuietMessage.result(valid.copy(count = 529).encode())).isNull()
        assertThat(QuietMessage.result(valid.copy(endOffset = 120_000).encode())).isNull()
        assertThat(QuietMessage.result(byteArrayOf(0))).isNull()
    }
}
