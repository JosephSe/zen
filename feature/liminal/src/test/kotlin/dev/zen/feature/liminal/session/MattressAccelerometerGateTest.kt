package dev.zen.feature.liminal.session

import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import dev.zen.feature.liminal.domain.AccelSample
import dev.zen.feature.liminal.domain.GateDecision
import dev.zen.feature.liminal.domain.NightstandPassthroughGate
import dev.zen.feature.liminal.domain.StillnessDetector
import dev.zen.feature.liminal.testing.AccelTraces
import dev.zen.feature.liminal.testing.FakeAccelerometerSource
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class MattressAccelerometerGateTest {
    private val t0 = 10_000_000L
    private val sixMinutes = 6.minutes.inWholeMilliseconds
    private val clock = FakeClock(initialElapsedRealtimeMs = t0)
    private val source = FakeAccelerometerSource()
    private val gate = MattressAccelerometerGate(source, clock)

    /** Starts sampling at [t0], plays [trace], then moves the clock to the window (t0 + 6 min). */
    private fun sampleFor6Minutes(trace: List<AccelSample>) {
        gate.beginSampling()
        source.emit(trace)
        clock.advanceByMillis(sixMinutes)
    }

    @Test
    fun stationaryTrace_firesOnTimeAndUnregistersTheSensorImmediately() = runTest {
        sampleFor6Minutes(AccelTraces.stationary(t0, sixMinutes))
        assertThat(source.isRegistered).isTrue()

        val decision = gate.evaluateBeforeCue()

        assertThat(decision).isEqualTo(GateDecision.FireNow)
        assertThat(source.isRegistered).isFalse()
        assertThat(source.unregistrations).isEqualTo(1)
        assertThat(gate.isListening).isFalse()
    }

    @Test
    fun tossAndTurnTrace_defersTenMinutesAndUnregistersTheSensor() = runTest {
        sampleFor6Minutes(AccelTraces.tossAndTurn(t0, sixMinutes, turnAtElapsed = t0 + 3.minutes.inWholeMilliseconds))

        val decision = gate.evaluateBeforeCue()

        assertThat(decision).isEqualTo(GateDecision.Defer(10.minutes))
        assertThat(source.isRegistered).isFalse()
    }

    @Test
    fun movementOlderThanFiveMinutes_isForgiven() = runTest {
        // The roll-over lands 5.5 min before the window: settled since, so the window opens.
        sampleFor6Minutes(AccelTraces.tossAndTurn(t0, sixMinutes, turnAtElapsed = t0 + 15_000L))

        assertThat(gate.evaluateBeforeCue()).isEqualTo(GateDecision.FireNow)
    }

    @Test
    fun aNewSamplingRun_forgetsTheLastWindowsMovement() = runTest {
        sampleFor6Minutes(AccelTraces.tossAndTurn(t0, sixMinutes, turnAtElapsed = t0 + 5.minutes.inWholeMilliseconds))
        assertThat(gate.evaluateBeforeCue()).isInstanceOf(GateDecision.Defer::class.java)

        val next = clock.elapsedRealtime()
        gate.beginSampling()
        source.emit(AccelTraces.stationary(next, 4.minutes.inWholeMilliseconds))
        clock.advanceByMillis(4.minutes.inWholeMilliseconds)

        assertThat(gate.evaluateBeforeCue()).isEqualTo(GateDecision.FireNow)
        assertThat(source.registrations).isEqualTo(2)
    }

    @Test
    fun stopSampling_unregistersAndIgnoresLateReadings() = runTest {
        gate.beginSampling()
        gate.beginSampling()
        assertThat(source.registrations).isEqualTo(1)

        gate.stopSampling()
        gate.stopSampling()

        assertThat(source.unregistrations).isEqualTo(1)
        assertThat(source.isRegistered).isFalse()
    }

    @Test
    fun noAccelerometer_alwaysFires() = runTest {
        val bare = MattressAccelerometerGate(FakeAccelerometerSource(available = false), clock)
        bare.beginSampling()
        clock.advanceByMillis(sixMinutes)

        assertThat(bare.isListening).isFalse()
        assertThat(bare.evaluateBeforeCue()).isEqualTo(GateDecision.FireNow)
    }

    @Test
    fun nightstandPassthrough_alwaysFires() = runTest {
        assertThat(NightstandPassthroughGate.evaluateBeforeCue()).isEqualTo(GateDecision.FireNow)
    }

    @Test
    fun detector_stillPhoneStaysFarBelowTheThreshold_aRollOverFarAbove() {
        val still = StillnessDetector()
        AccelTraces.stationary(t0, sixMinutes).forEach(still::add)
        assertThat(still.peakDelta).isLessThan(0.1f)
        assertThat(still.lastMovementAt).isNull()

        val turning = StillnessDetector()
        val turnAt = t0 + 60_000L
        AccelTraces.tossAndTurn(t0, sixMinutes, turnAtElapsed = turnAt).forEach(turning::add)
        assertThat(turning.peakDelta).isGreaterThan(1f)
        assertThat(turning.lastMovementAt).isAtLeast(turnAt)
        // Settled in the new orientation afterwards: nothing flagged a minute later.
        assertThat(turning.lastMovementAt).isLessThan(turnAt + 60_000L)
    }

    @Test
    fun detector_reseedsAfterAGapInsteadOfReportingAJump() {
        val detector = StillnessDetector()
        detector.add(AccelSample(t0, 0f, 0f, 9.81f))
        detector.add(AccelSample(t0 + 200, 0f, 0f, 9.81f))
        // The phone was turned over while no readings arrived (sensor paused for 30 s).
        detector.add(AccelSample(t0 + 30_200, 0f, 0f, -9.81f))
        detector.add(AccelSample(t0 + 30_400, 0f, 0f, -9.81f))

        assertThat(detector.lastMovementAt).isNull()
    }
}
