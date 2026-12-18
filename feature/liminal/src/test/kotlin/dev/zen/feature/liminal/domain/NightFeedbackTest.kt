package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.ui.setup.projectNight
import org.junit.Test

class NightFeedbackTest {
    private val record = NightRecord(
        1, LiminalMode.PASSIVE_TLR, PlacementMode.NIGHTSTAND,
        "Bedroom", "bell", 0, 1, true, 0, 3, 0, NightOutcome.COMPLETED,
    )

    @Test
    fun distinguishesPlaybackFromAttemptsAndSkippedCues() {
        val feedback = record.copy(
            events = listOf(
                NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 1, deliveryStatus = "LEGACY_ATTEMPT"),
                NightLogEvent(
                    NightEventKind.OUTPUT_REPORT,
                    2,
                    eventDetail = "GHOST",
                    deliveryStatus = "SKIPPED",
                    suppressionReason = "DND",
                ),
                NightLogEvent(NightEventKind.CONDITIONING_PULSE, 3, deliveryStatus = "EMITTED"),
            ),
        ).chimeFeedback()
        assertThat(feedback).contains("1 attempted")
        assertThat(feedback).contains("Do Not Disturb")
        assertThat(feedback).contains("Delayed 3 times")
        assertThat(feedback).doesNotContain("played")
    }

    @Test
    fun captureOnlySummaryAndLegacyHistoryRemainDistinct() {
        val contract = ContractRecord(SilenceContract(captureOnly = true), 1, false, false, false, 0, 0, 0, false)
        val quiet = record.copy(contract = contract)
        assertThat(quiet.playback().summary).contains("No chimes scheduled")
        assertThat(quiet.chimeFeedback()).contains("Capture only")
        assertThat(record.playback().summary).contains("Delayed")
        val emitted = record.copy(
            events = listOf(
                NightLogEvent(NightEventKind.GHOST_CUE_FIRED, 1, deliveryStatus = "EMITTED"),
            ),
        )
        assertThat(emitted.playback().summary).isEqualTo("1 played")
    }

    @Test
    fun previewUsesActualCutoffAndConditioning() {
        val config = LiminalConfig(
            profile = AcousticProfile(1, "Room"),
            contract = SilenceContract(cutoffMinute = 288, zone = "UTC"),
        )
        val preview = projectNight(config, 0)
        assertThat(preview.cueWalls.first()).isEqualTo(preview.cutoffWall)
        val silent = projectNight(config.copy(contract = config.contract.copy(captureOnly = true)), 0)
        assertThat(silent.cueWalls).isEmpty()
    }
}
