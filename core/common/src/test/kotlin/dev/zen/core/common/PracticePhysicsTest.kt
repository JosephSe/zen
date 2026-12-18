package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PracticePhysicsTest {
    @Test
    fun shieldEngagesOnlyAfterASustainedInversionAndReleasesOnLift() {
        assertThat(FaceDownShield.next(false, -9f, 1_499L)).isFalse()
        assertThat(FaceDownShield.next(false, -9f, 1_500L)).isTrue()
        assertThat(FaceDownShield.next(true, -9f, 5_000L)).isTrue()
        assertThat(FaceDownShield.next(true, -5f, 249L)).isTrue()
        assertThat(FaceDownShield.next(true, -5f, 250L)).isFalse()
    }

    @Test
    fun whisperQuartersStayDarkAndFinishedStagesStaySilent() {
        assertThat(MalaWhisper.pulses(0, 24)).isEqualTo(1)
        assertThat(MalaWhisper.pulses(5, 24)).isEqualTo(1)
        assertThat(MalaWhisper.pulses(6, 24)).isEqualTo(2)
        assertThat(MalaWhisper.pulses(17, 24)).isEqualTo(3)
        assertThat(MalaWhisper.pulses(18, 24)).isEqualTo(4)
        assertThat(MalaWhisper.pulses(23, 24)).isEqualTo(4)
        assertThat(MalaWhisper.pulses(24, 24)).isEqualTo(0)
    }

    @Test
    fun cadenceDropsPausesAndFitsIn216Bytes() {
        val taps = listOf(0L, 19_000L, 40_000L)
        val paused = CadenceDrift.gaps(listOf(0L, 10_000L))
        assertThat(paused.single()).isEqualTo(100)
        val packed = CadenceDrift.pack(List(107) { 190 })
        assertThat(packed.size).isAtMost(216)
        assertThat(CadenceDrift.unpack(packed)).hasSize(107)
        val lengthening = List(16) { index -> 100 + index * 20 }
        val summary = CadenceDrift.summary(lengthening)
        assertThat(summary).contains("First quarter median")
        assertThat(summary).contains("final quarter median")
        assertThat(taps).isNotEmpty()
    }

    @Test
    fun fitRoundsStopsOnTheExactBoundaryAndLeavesSpare() {
        val fit = FitRounds.select(4 * 60_000L, 90_000L, 30_000L, 6, 12 * 60_000L)
        assertThat(fit!!.rounds).isEqualTo(4)
        assertThat(fit.spareMs).isEqualTo(30_000L)
        val edge = 4 * 60_000L + 4 * 90_000L + 3 * 30_000L
        assertThat(FitRounds.select(4 * 60_000L, 90_000L, 30_000L, 6, edge)!!.rounds).isEqualTo(4)
        assertThat(FitRounds.select(4 * 60_000L, 90_000L, 30_000L, 6, edge - 1)!!.rounds).isEqualTo(3)
        assertThat(FitRounds.select(10_000L, 5_000L, 0L, 3, 25_000L)!!.rounds).isEqualTo(3)
        assertThat(FitRounds.select(60_000L, 90_000L, 0L, 4, 50_000L)).isNull()
    }

    @Test
    fun lateSlotKeepsAStillnessMarginBeforeCutoff() {
        val gate = 0L
        val cutoff = 4 * 60 * 60_000L
        val still = 6 * 60_000L
        val starts = LateRemSlots.starts(gate, cutoff, still)
        assertThat(starts).hasSize(3)
        assertThat(starts.first()).isEqualTo(gate)
        assertThat(starts.last()).isLessThan(cutoff)
        assertThat(LateRemSlots.starts(gate, gate, still)).isEmpty()
    }

    @Test
    fun bedTurnIgnoresThePingAndNamesACleanTurn() {
        val quiet = (0L..20_400L step 200L).map { it to 0.1f }
        assertThat(BedTurnCheck.evaluate(quiet, 1f)).isEqualTo(BedTurnCheck.Verdict.NO_TURN)
        val turn = quiet.map { (t, v) -> if (t in 11_000L..12_000L) t to 2f else t to v }
        assertThat(BedTurnCheck.evaluate(turn, 1f)).isEqualTo(BedTurnCheck.Verdict.MOVEMENT_REGISTERED)
        val ping = quiet.map { (t, v) -> if (t in 10_000L..10_300L) t to 3f else t to v }
        assertThat(BedTurnCheck.evaluate(ping, 1f)).isEqualTo(BedTurnCheck.Verdict.NO_TURN)
        val noisy = quiet.map { (t, v) -> if (t in 5_000L..5_400L) t to 2f else t to v }
        assertThat(BedTurnCheck.evaluate(noisy, 1f)).isEqualTo(BedTurnCheck.Verdict.MOVEMENT_WHILE_STILL)
        assertThat(BedTurnCheck.evaluate(listOf(0L to 0f, 5_000L to 0f), 1f)).isEqualTo(BedTurnCheck.Verdict.UNAVAILABLE)
    }

    @Test
    fun horizonRejectsSub80HumAndClassifiesTheDelta() {
        val rate = 8_000
        val hum = tone(50.0, rate)
        val voice = tone(400.0, rate)
        val humLevel = AcousticHorizon.bandRmsDbfs(hum, rate, 174.0, 792.0)
        val voiceLevel = AcousticHorizon.bandRmsDbfs(voice, rate, 174.0, 792.0)
        assertThat(voiceLevel).isGreaterThan(humLevel + 6.0)
        assertThat(AcousticHorizon.advice(7.0)).isEqualTo(AcousticHorizon.Advice.MASKED)
        assertThat(AcousticHorizon.advice(-9.0)).isEqualTo(AcousticHorizon.Advice.STARTLE)
        val buffer = shortArrayOf(1, 2, 3)
        AcousticHorizon.wipe(buffer)
        assertThat(buffer.all { it.toInt() == 0 }).isTrue()
    }

    @Test
    fun capsuleRoundTripsAndRejectsTampering() {
        val pass = "a long passphrase".toCharArray()
        val sealed = ZenCapsule.seal(pass, mapOf("manifest.json" to """{"schema":14}""".encodeToByteArray(), "a.m4a" to byteArrayOf(1, 2, 3, 4)))
        val opened = ZenCapsule.open(pass, sealed)
        assertThat(opened.getValue("manifest.json").decodeToString()).contains("14")
        assertThat(opened.getValue("a.m4a").contentEquals(byteArrayOf(1, 2, 3, 4))).isTrue()
        sealed[40] = (sealed[40].toInt() xor 0xFF).toByte()
        val failed = runCatching { ZenCapsule.open(pass, sealed) }
        assertThat(failed.isFailure).isTrue()
        assertThat(runCatching { ZenCapsule.open("wrong".toCharArray(), ZenCapsule.seal(pass, mapOf("a" to byteArrayOf(1)))) }.isFailure).isTrue()
    }

    private fun tone(hz: Double, rate: Int): ShortArray {
        val out = ShortArray(rate)
        for (i in out.indices) {
            out[i] = (kotlin.math.sin(2 * Math.PI * hz * i / rate) * 8000).toInt().toShort()
        }
        return out
    }
}
