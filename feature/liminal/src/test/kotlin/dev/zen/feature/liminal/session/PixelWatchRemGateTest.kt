package dev.zen.feature.liminal.session

import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristVerdict
import dev.zen.core.wrist.WristVerdicts
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.GateDecision
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightstandPassthroughGate
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.domain.RemGate
import dev.zen.feature.liminal.testing.AccelTraces
import dev.zen.feature.liminal.testing.FakeAccelerometerSource
import dev.zen.feature.liminal.testing.FakeWristLink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class PixelWatchRemGateTest {
    private val t0 = 10_000_000L
    private val minute = 60_000L
    private val clock = FakeClock(initialElapsedRealtimeMs = t0)
    private val accel = FakeAccelerometerSource()
    private val mattress = MattressAccelerometerGate(accel, clock)
    private val link = FakeWristLink()
    private val verdicts = WristVerdicts()

    private fun TestScope.gate(fallback: RemGate = mattress) = PixelWatchRemGate(link, verdicts, clock, backgroundScope, fallback)

    /** The watch answers [verdict] [minutesIn] minutes into sampling. */
    private fun watchSays(verdict: WristVerdict, minutesIn: Long = 4) {
        verdicts.record(verdict, t0 + minutesIn * minute)
    }

    @Test
    fun beginSampling_asksTheWatchOnce_andStartsTheMattressSensorAsABackup() = runTest {
        val gate = gate()
        gate.beginSampling()
        gate.beginSampling()
        runCurrent()

        assertThat(link.paths).containsExactly(WristProtocol.QUERY_STATE)
        assertThat(accel.isRegistered).isTrue()
    }

    @Test
    fun aStillWristWithREMLikePulse_firesEvenWhenTheMattressFeltMovement() = runTest {
        val gate = gate()
        gate.beginSampling()
        accel.emit(AccelTraces.tossAndTurn(t0, 6 * minute, turnAtElapsed = t0 + 4 * minute))
        watchSays(WristVerdict.FIRE_NOW, minutesIn = 5)
        clock.advanceByMillis(6 * minute)

        assertThat(gate.evaluateBeforeCue()).isEqualTo(GateDecision.FireNow)
        runCurrent()
        // Both sensors stop before the decision is used.
        assertThat(accel.isRegistered).isFalse()
        assertThat(link.paths).containsExactly(WristProtocol.QUERY_STATE, WristProtocol.STOP_SAMPLING).inOrder()
    }

    @Test
    fun wristMovementOrDeepSleep_defersTenMinutesOnAStillMattress() = runTest {
        val gate = gate()
        gate.beginSampling()
        accel.emit(AccelTraces.stationary(t0, 6 * minute))
        watchSays(WristVerdict.DEFER, minutesIn = 5)
        clock.advanceByMillis(6 * minute)

        assertThat(gate.evaluateBeforeCue()).isEqualTo(GateDecision.Defer(10.minutes))
    }

    @Test
    fun watchDisconnected_degradesToTheMattressGate() = runTest {
        link.reachable = false
        val gate = gate()
        gate.beginSampling()
        accel.emit(AccelTraces.tossAndTurn(t0, 6 * minute, turnAtElapsed = t0 + 4 * minute))
        clock.advanceByMillis(6 * minute)

        assertThat(gate.evaluateBeforeCue()).isEqualTo(GateDecision.Defer(10.minutes))
    }

    @Test
    fun watchCharging_answersUnknown_andTheNightstandOpensOnTime() = runTest {
        val gate = gate(fallback = NightstandPassthroughGate)
        gate.beginSampling()
        watchSays(WristVerdict.UNKNOWN, minutesIn = 0)
        clock.advanceByMillis(6 * minute)

        assertThat(gate.evaluateBeforeCue()).isEqualTo(GateDecision.FireNow)
    }

    @Test
    fun aVerdictFromBeforeThisWindowOrTooOld_isIgnored() = runTest {
        // Left over from the previous window.
        verdicts.record(WristVerdict.DEFER, t0 - minute)
        val gate = gate(fallback = NightstandPassthroughGate)
        gate.beginSampling()
        clock.advanceByMillis(6 * minute)
        assertThat(gate.evaluateBeforeCue()).isEqualTo(GateDecision.FireNow)

        // Arrived during sampling, but the watch then went silent for > 2 min.
        gate.beginSampling()
        verdicts.record(WristVerdict.DEFER, clock.elapsedRealtime() + minute)
        clock.advanceByMillis(6 * minute)
        assertThat(gate.evaluateBeforeCue()).isEqualTo(GateDecision.FireNow)
    }

    @Test
    fun stopSampling_tellsTheWatchOnlyWhenItWasAsked() = runTest {
        val gate = gate()
        gate.stopSampling()
        runCurrent()
        assertThat(link.paths).isEmpty()

        gate.beginSampling()
        gate.stopSampling()
        runCurrent()
        assertThat(link.paths).containsExactly(WristProtocol.QUERY_STATE, WristProtocol.STOP_SAMPLING).inOrder()
        assertThat(accel.isRegistered).isFalse()
    }

    @Test
    fun gatesAreChosenPerNight_withTheWatchWrappingThePlacementGate() = runTest {
        val gates = RemGatesImpl(mattress, link, verdicts, clock, backgroundScope)
        val profile = AcousticProfile(id = 1L, name = "Pillow")

        assertThat(gates.forNight(LiminalConfig(profile = profile))).isSameInstanceAs(mattress)
        assertThat(gates.forNight(LiminalConfig(profile = profile, placementMode = PlacementMode.NIGHTSTAND))).isSameInstanceAs(NightstandPassthroughGate)
        val wristMattress = gates.forNight(LiminalConfig(profile = profile, wristGate = true))
        assertThat(wristMattress).isInstanceOf(PixelWatchRemGate::class.java)
        assertThat(gates.forNight(LiminalConfig(profile = profile, wristGate = true))).isSameInstanceAs(wristMattress)
        assertThat(gates.forNight(LiminalConfig(profile = profile, placementMode = PlacementMode.NIGHTSTAND, wristGate = true)))
            .isNotSameInstanceAs(wristMattress)
    }

    // Each message went out in its own coroutine, so a slow hop could deliver "stop" before "start".
    @Test
    fun messagesReachTheWatchInTheOrderTheyWereSent_evenWhenTheFirstIsSlow() = runTest {
        link.latencyMs = { path -> if (path == WristProtocol.QUERY_STATE) 2_000L else 0L }
        val gate = gate()
        gate.beginSampling()
        gate.stopSampling()
        gate.beginSampling()
        advanceTimeBy(10_000L)

        assertThat(link.paths).containsExactly(WristProtocol.QUERY_STATE, WristProtocol.STOP_SAMPLING, WristProtocol.QUERY_STATE).inOrder()
    }
}
