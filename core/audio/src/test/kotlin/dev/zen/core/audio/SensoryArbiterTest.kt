package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.Clock
import org.junit.Test
import java.time.ZoneId

class SensoryArbiterTest {
    private class FakeClock(var elapsedMs: Long = 10_000L) : Clock {
        override fun elapsedRealtime(): Long = elapsedMs

        override fun currentTimeMillis(): Long = elapsedMs

        override fun zoneId(): ZoneId = ZoneId.of("UTC")
    }

    private class RecordingHaptics : HapticCuePlayer {
        val calls = mutableListOf<String>()

        override fun beadTick() {
            calls += "bead"
        }

        override fun milestoneTick() {
            calls += "milestone"
        }

        override fun holdRamp() {
            calls += "hold"
        }

        override fun bellPulse() {
            calls += "bell"
        }

        override fun jyotiSwell() {
            calls += "swell"
        }

        override fun breathWave(durationMs: Long, rising: Boolean) {
            calls += if (rising) "wave_up" else "wave_down"
        }

        override fun cancel() {
            calls += "cancel"
        }
    }

    @Test
    fun captureAck_dropsAfter500MsStaleThreshold() {
        val clock = FakeClock(10_000L)
        val haptics = RecordingHaptics()
        val arbiter = SensoryArbiterImpl(haptics, clock)

        clock.elapsedMs = 10_500L
        assertThat(arbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = 10_000L) { it.beadTick() }).isTrue()

        clock.elapsedMs = 10_501L
        assertThat(arbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = 10_000L) { it.beadTick() }).isFalse()
        assertThat(haptics.calls).containsExactly("bead")
    }

    @Test
    fun stageBoundary_suppressesWaveUntilBoundaryExpires_whileCaptureAckPreemptsBoth() {
        val clock = FakeClock(10_000L)
        val haptics = RecordingHaptics()
        val arbiter = SensoryArbiterImpl(haptics, clock)

        // Stage boundary swell holds actuator for 2_000 ms.
        assertThat(
            arbiter.request(SensoryPriority.STAGE_BOUNDARY, createdAtElapsed = 10_000L, durationMs = 2_000L) {
                it.jyotiSwell()
            },
        ).isTrue()

        // Lower-priority wave is suppressed during the boundary swell.
        assertThat(
            arbiter.request(SensoryPriority.WAVE, createdAtElapsed = 10_500L, durationMs = 5_000L) {
                it.breathWave(5_000L, rising = true)
            },
        ).isFalse()

        // Higher-priority capture ack preempts without queuing.
        clock.elapsedMs = 10_600L
        assertThat(
            arbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = 10_600L, durationMs = 50L) {
                it.beadTick()
            },
        ).isTrue()

        // After boundary + ack expire, wave resumes.
        clock.elapsedMs = 12_100L
        assertThat(
            arbiter.request(SensoryPriority.WAVE, createdAtElapsed = 12_100L, durationMs = 5_000L) {
                it.breathWave(5_000L, rising = true)
            },
        ).isTrue()

        assertThat(haptics.calls).containsExactly("swell", "bead", "wave_up").inOrder()
    }

    @Test
    fun stopAll_cancelsActuatorAndClearsPriorityBlock() {
        val clock = FakeClock(10_000L)
        val haptics = RecordingHaptics()
        val arbiter = SensoryArbiterImpl(haptics, clock)

        arbiter.request(SensoryPriority.STAGE_BOUNDARY, createdAtElapsed = 10_000L, durationMs = 2_000L) {
            it.jyotiSwell()
        }
        arbiter.stopAll()

        assertThat(
            arbiter.request(SensoryPriority.PREVIEW, createdAtElapsed = 10_050L, durationMs = 100L) {
                it.beadTick()
            },
        ).isTrue()
        assertThat(haptics.calls).containsExactly("swell", "cancel", "bead").inOrder()
    }
}
