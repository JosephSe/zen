package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class SoundBudgetTest {
    private val wall = Instant.parse("2026-12-18T22:00:00Z").toEpochMilli()
    private val profile = AcousticProfile(id = 1L, name = "Bed")

    private fun night(
        captureOnly: Boolean = false,
        conditioning: Boolean = true,
        windows: Int = 3,
        pulses: Int = 3,
        slot: Int? = null,
        wrist: WristCueMode = WristCueMode.OFF,
        placement: PlacementMode = PlacementMode.MATTRESS_PILLOW,
        gateHours: Int = 4,
    ) = LiminalConfig(
        profile = profile,
        runBedtimeConditioning = conditioning,
        cueWindowCount = windows,
        ladderPulsesPerWindow = pulses,
        singleChimeSlot = slot,
        wristCue = wrist,
        placementMode = placement,
        silenceGate = gateHours.hours + 45.minutes,
        remWindowSpan = 2.hours,
        contract = SilenceContract(captureOnly = captureOnly, cutoffMinute = 8 * 60, zone = "UTC"),
    )

    @Test
    fun headlineMatchesTheCuesTheRuntimeWouldSchedule() {
        val cases = listOf(
            night(captureOnly = true) to 0,
            night(conditioning = false, windows = 1, pulses = 1, slot = 2) to 1,
            night(conditioning = false) to 9,
            night(conditioning = true) to 13,
            night(conditioning = true, placement = PlacementMode.NIGHTSTAND) to 13,
            night(wrist = WristCueMode.WRIST_ONLY, conditioning = true) to 0,
            night(conditioning = true, gateHours = 20) to 4,
        )
        cases.forEach { (config, expected) ->
            val counted = SoundBudget.maximum(config, 0L, wall)
            val armed = if (config.wristCue != WristCueMode.OFF) {
                config.copy(contract = config.contract.copy(captureOnly = true), runBedtimeConditioning = false)
            } else {
                config
            }
            val runtime = LiminalTimeline.start(armed, 0L, wall)
            val scheduled = runtime.pendingCues.count { it.kind != CueKind.NOD && it.atElapsed < runtime.outputs.cutoffElapsed }
            check(counted == scheduled && counted == expected) {
                "got $counted scheduled $scheduled expected $expected capture=${config.contract.captureOnly} cond=${config.runBedtimeConditioning} slot=${config.singleChimeSlot} cues=${runtime.pendingCues.size}"
            }
        }
        assertThat(SoundBudget.sentence(0)).isEqualTo("No scheduled sounds")
        assertThat(SoundBudget.sentence(1)).isEqualTo("Up to 1 sound")
        assertThat(SoundBudget.sentence(13)).isEqualTo("Up to 13 sounds")
    }
}
