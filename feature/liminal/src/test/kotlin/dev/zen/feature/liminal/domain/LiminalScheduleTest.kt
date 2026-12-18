package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class LiminalScheduleTest {
    private val profile = AcousticProfile(1, "Bedside")

    @Test
    fun cutoffEqualityAndExpiredWindowsDoNotThrow() {
        val wall = LocalDateTime.of(2026, 12, 18, 23, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val expired = plan(wall, cutoffMinute = 30, slot = 2, gate = 4.hours)
        assertThat(LiminalTimeline.scheduleBlocker(expired, 0, wall)).contains("cutoff")
        val started = LiminalTimeline.start(expired, 0, wall)
        assertThat(started.pendingCues.none { it.kind == CueKind.GHOST }).isTrue()
        assertThat(started.endsAtElapsed).isNotNull()
    }

    @Test
    fun midnightRolloverStillProjectsThreeSlots() {
        val wall = LocalDateTime.of(2026, 12, 18, 23, 50).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val config = plan(wall, cutoffMinute = 30, slot = 2, gate = 30.minutes)
        val slots = LiminalTimeline.chimeSlots(config, 0, wall)
        assertThat(slots).hasSize(3)
        assertThat(slots.all { it != null }).isTrue()
        assertThat(LiminalTimeline.scheduleBlocker(config, 0, wall)).isNull()
        val night = LiminalTimeline.start(config, 0, wall)
        val ghosts = night.pendingCues.filter { it.kind == CueKind.GHOST && it.pulseIndex == 0 }
        assertThat(ghosts).hasSize(1)
        assertThat(ghosts.single().atElapsed).isEqualTo(slots[2])
    }

    @Test
    fun dstGapAndALaterClockDoNotCrash() {
        val zone = ZoneId.of("America/New_York")
        val beforeGap = LocalDateTime.of(2026, 3, 8, 1, 30).atZone(zone).toInstant().toEpochMilli()
        val across = plan(beforeGap, cutoffMinute = 150, slot = 1, gate = 30.minutes, zone = zone.id)
        assertThat(LiminalTimeline.start(across, 0, beforeGap).endsAtElapsed).isNotNull()
        val later = beforeGap + 3 * 60 * 60 * 1000
        assertThat(LiminalTimeline.start(across.copy(contract = across.contract.copy()), 0, later).endsAtElapsed).isNotNull()
    }

    private fun plan(
        wall: Long,
        cutoffMinute: Int,
        slot: Int,
        gate: kotlin.time.Duration,
        zone: String = "UTC",
    ) = LiminalConfig(
        profile = profile,
        runBedtimeConditioning = false,
        silenceGate = gate,
        singleChimeSlot = slot,
        cueWindowCount = 1,
        contract = SilenceContract(captureOnly = false, cutoffMinute = cutoffMinute, zone = zone),
    )
}
