package dev.zen.core.wrist

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.sin

class WristRemClassifierTest {
    private val t0 = 50_000_000L
    private val minute = 60_000L

    /** One beat-to-beat reading per second for [minutes], around [meanBpm] with [swingBpm] of variation. */
    private fun heartRate(minutes: Int, meanBpm: Float, swingBpm: Float, from: Long = t0): List<HrSample> = (0 until minutes * 60).map { s ->
        // Irregular REM-like swings: two incommensurate waves.
        val wobble = (sin(s / 7.0) * 0.7 + sin(s / 2.3) * 0.3).toFloat()
        HrSample(from + s * 1_000L, meanBpm + swingBpm * wobble)
    }

    private val session get() = WristSamplingSession(startedElapsed = t0)

    @Test
    fun variableHeartRate_onAStillWrist_firesNow() {
        val s = session
        heartRate(minutes = 4, meanBpm = 62f, swingBpm = 6f).forEach(s::addHeartRate)

        assertThat(s.verdict(nowElapsed = t0 + 4 * minute, charging = false)).isEqualTo(WristVerdict.FIRE_NOW)
    }

    @Test
    fun steadyLowHeartRate_looksLikeDeepSleep_andDefers() {
        val s = session
        heartRate(minutes = 4, meanBpm = 52f, swingBpm = 0.8f).forEach(s::addHeartRate)

        assertThat(s.verdict(nowElapsed = t0 + 4 * minute, charging = false)).isEqualTo(WristVerdict.DEFER)
    }

    @Test
    fun recentWristMovement_defersEvenWithREMLikeHeartRate() {
        val s = session
        heartRate(minutes = 4, meanBpm = 62f, swingBpm = 6f).forEach(s::addHeartRate)
        // Still wrist, then a roll-over 1 min before the decision.
        (0 until 180).forEach { i -> s.addMotion(AccelSample(t0 + i * 1_000L, 0f, 0f, 9.81f)) }
        s.addMotion(AccelSample(t0 + 3 * minute, 4f, 3f, 7f))

        assertThat(s.verdict(nowElapsed = t0 + 4 * minute, charging = false)).isEqualTo(WristVerdict.DEFER)
    }

    @Test
    fun movementOlderThanTheLookback_isForgiven() {
        val s = WristSamplingSession(startedElapsed = t0 - 6 * minute)
        s.addMotion(AccelSample(t0 - 6 * minute, 0f, 0f, 9.81f))
        s.addMotion(AccelSample(t0 - 6 * minute + 1_000L, 4f, 3f, 7f))
        (0 until 240).forEach { i -> s.addMotion(AccelSample(t0 + i * 1_000L, 0f, 0f, 9.81f)) }
        heartRate(minutes = 4, meanBpm = 62f, swingBpm = 6f).forEach(s::addHeartRate)

        assertThat(s.verdict(nowElapsed = t0 + 4 * minute, charging = false)).isEqualTo(WristVerdict.FIRE_NOW)
    }

    // A watch lying on the nightstand reads no pulse; knocking it must not look like a restless sleeper.
    @Test
    fun movementWithoutAHeartRate_isUnknown_notDefer() {
        val s = session
        s.addMotion(AccelSample(t0 + 3 * minute - 1_000L, 0f, 0f, 9.81f))
        s.addMotion(AccelSample(t0 + 3 * minute, 4f, 3f, 7f))

        assertThat(s.verdict(nowElapsed = t0 + 4 * minute, charging = false)).isEqualTo(WristVerdict.UNKNOWN)
    }

    @Test
    fun movementWithTooFewHeartRateReadings_isUnknown_notDefer() {
        val s = session
        heartRate(minutes = 4, meanBpm = 62f, swingBpm = 6f).take(30).forEach(s::addHeartRate)
        s.addMotion(AccelSample(t0 + 3 * minute - 1_000L, 0f, 0f, 9.81f))
        s.addMotion(AccelSample(t0 + 3 * minute, 4f, 3f, 7f))

        assertThat(s.verdict(nowElapsed = t0 + 4 * minute, charging = false)).isEqualTo(WristVerdict.UNKNOWN)
    }

    @Test
    fun onTheCharger_isUnknown_soThePhoneDecides() {
        val s = session
        heartRate(minutes = 4, meanBpm = 62f, swingBpm = 6f).forEach(s::addHeartRate)

        assertThat(s.verdict(nowElapsed = t0 + 4 * minute, charging = true)).isEqualTo(WristVerdict.UNKNOWN)
    }

    @Test
    fun tooLittleHeartRate_isUnknown() {
        val s = session
        // 30 s of readings: the sensor lost contact.
        heartRate(minutes = 4, meanBpm = 62f, swingBpm = 6f).take(30).forEach(s::addHeartRate)

        assertThat(s.verdict(nowElapsed = t0 + 4 * minute, charging = false)).isEqualTo(WristVerdict.UNKNOWN)
    }

    @Test
    fun onlyTheLastThreeMinutesOfHeartRateCount() {
        val s = session
        // Restless early, then steady: the steady tail decides.
        heartRate(minutes = 3, meanBpm = 70f, swingBpm = 8f).forEach(s::addHeartRate)
        heartRate(minutes = 3, meanBpm = 52f, swingBpm = 0.5f, from = t0 + 3 * minute).forEach(s::addHeartRate)

        assertThat(s.verdict(nowElapsed = t0 + 6 * minute, charging = false)).isEqualTo(WristVerdict.DEFER)
    }

    @Test
    fun zeroOrMissingReadings_areIgnored() {
        val s = session
        (0 until 240).forEach { i -> s.addHeartRate(HrSample(t0 + i * 1_000L, 0f)) }

        assertThat(s.verdict(nowElapsed = t0 + 4 * minute, charging = false)).isEqualTo(WristVerdict.UNKNOWN)
    }

    @Test
    fun aVerdictIsReadyOnlyAfterThreeMinutes() {
        val s = session
        assertThat(s.ready(t0 + 2 * minute)).isFalse()
        assertThat(s.ready(t0 + 3 * minute)).isTrue()
    }

    @Test
    fun staleHeartRateSamples_overMaxAge_returnUnknown() {
        val s = session
        heartRate(minutes = 4, meanBpm = 62f, swingBpm = 6f).forEach(s::addHeartRate)
        val latest = t0 + 239_000L

        assertThat(s.verdict(nowElapsed = latest + WristVerdicts.MAX_AGE_MS, charging = false)).isEqualTo(WristVerdict.FIRE_NOW)
        assertThat(s.verdict(nowElapsed = latest + WristVerdicts.MAX_AGE_MS + 1L, charging = false)).isEqualTo(WristVerdict.UNKNOWN)
    }
}
