package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.session.NightRuntimeCodec
import org.junit.Test
import java.time.Instant

class NightOutputPolicyTest {
    private val wall = Instant.parse("2026-10-24T21:00:00Z").toEpochMilli()
    private val config = LiminalConfig(
        profile = AcousticProfile(1, "Test"),
        runBedtimeConditioning = false,
        contract = SilenceContract(zone = "Europe/London"),
    )
    private val night = LiminalTimeline.start(config, 1000, wall)
    private val cue = night.pendingCues.first()
    private val at = cue.atElapsed
    private fun restore(rt: NightRuntime) = requireNotNull(NightRuntimeCodec.decode(NightRuntimeCodec.encode(rt)))

    @Test fun boundedOutputAcrossEveryClaimAndRestore() {
        assertThat(night.pendingCues).hasSize(3)
        var rt = LiminalTimeline.start(config.copy(ladderPulsesPerWindow = 3, cueWindowCount = 10), 1000, wall)
        val cues = rt.pendingCues
        assertThat(cues).hasSize(9)
        for ((index, c) in cues.withIndex()) {
            assertThat(NightOutputPolicy.reason(rt, c, c.atElapsed, rt.wallTimeOf(c.atElapsed))).isNull()
            val claimed = rt.outputs.record(c, null, rt.startedElapsed)
            assertThat(claimed.record(c, null, rt.startedElapsed)).isEqualTo(claimed)
            val snapshot = restore(rt.copy(outputs = claimed))
            val recovered = snapshot.outputs.recover()
            assertThat(recovered.receipts.last().status).isEqualTo(Delivery.DELIVERY_UNCERTAIN)
            assertThat(recovered.claimedPulses).isEqualTo(index + 1)
            val emitted = claimed.resolve(claimed.receipts.last().id, Delivery.EMITTED)
            rt = restore(snapshot.copy(outputs = emitted))
            assertThat(rt.outputs.recover().receipts.last().status).isEqualTo(Delivery.EMITTED)
        }
        assertThat(rt.outputs.claimedAudioMs).isEqualTo(27000L)
        assertThat(NightOutputPolicy.reason(rt, cue, at, wall)).isEqualTo(Suppression.BUDGET)
        assertThat(NightOutputPolicy.reason(night.copy(outputs = night.outputs.copy(claimedAudioMs = 28000)), cue, at, wall)).isEqualTo(Suppression.BUDGET)
    }

    @Test fun shelterExtendsAndLateAlarmCannotReplay() {
        val first = LiminalTimeline.tap(night, at - 720001).runtime
        val second = restore(LiminalTimeline.tap(first, at - 719999).runtime)
        assertThat(second.outputs.protectedUntil).isEqualTo(at + 1)
        assertThat(NightOutputPolicy.reason(second, cue, at + 30000, wall)).isEqualTo(Suppression.SHELTER)
        assertThat(second.endsAtElapsed).isEqualTo(night.endsAtElapsed)
        assertThat(NightOutputPolicy.reason(second, night.pendingCues[1], night.pendingCues[1].atElapsed, wall)).isNull()
    }

    @Test fun clockChangeCannotExtendAnOriginalCutoffAcrossDst() {
        val state = restore(night).outputs
        assertThat(state.cutoffWall).isEqualTo(Instant.parse("2026-10-25T08:00:00Z").toEpochMilli())
        assertThat(NightOutputPolicy.reason(night, cue, state.cutoffElapsed, wall)).isEqualTo(Suppression.CUTOFF)
        assertThat(NightOutputPolicy.reason(night, cue, at, state.cutoffWall)).isEqualTo(Suppression.CUTOFF)
    }

    @Test fun silencePrecedesCalibrationBudgetAvailabilityAndGate() {
        for (quiet in listOf(false, true)) {
            for (mic in listOf(false, true)) {
                for (matched in listOf(false, true)) {
                    for (route in listOf(null, Suppression.MUTED, Suppression.DND, Suppression.UNAVAILABLE)) {
                        for (sensor in listOf(false, true)) {
                            val rt = night.copy(outputs = night.outputs.copy(quiet = quiet, recording = mic))
                            val expected = when {
                                quiet -> Suppression.QUIET
                                mic -> Suppression.RECORDING
                                !matched -> Suppression.CALIBRATION
                                route != null -> route
                                !sensor -> Suppression.SENSOR
                                else -> Suppression.STALE
                            }
                            assertThat(NightOutputPolicy.reason(rt, cue, at + 61000, wall, matched, route, sensor)).isEqualTo(expected)
                        }
                    }
                }
            }
        }
    }
}
