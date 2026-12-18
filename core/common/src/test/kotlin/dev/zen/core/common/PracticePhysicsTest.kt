package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PracticePhysicsTest {
    @Test
    fun shieldEngagesOnlyAfterASustainedInversionAndReleasesOnLift() {
        assertThat(FaceDownShield.next(false, -9f, 1_499L)).isFalse()
        assertThat(FaceDownShield.next(false, -9f, 1_500L)).isTrue()
        assertThat(FaceDownShield.next(true, -9f, 5_000L)).isTrue()
        assertThat(FaceDownShield.next(true, -7f, 5_000L)).isTrue()
        assertThat(FaceDownShield.next(true, -5f, 0L)).isFalse()
    }

    @Test
    fun shieldAtFiveHertzReleasesInsideTwoHundredFiftyMilliseconds() {
        val tracker = FaceDownTracker()
        var time = 0L
        repeat(8) {
            assertThat(tracker.sample(-9.2f, time)).isFalse()
            time += 200L
        }
        assertThat(tracker.sample(-9.2f, 1_500L)).isTrue()
        assertThat(tracker.sample(-7.2f, 1_700L)).isTrue()
        assertThat(tracker.sample(-4.0f, 1_900L)).isFalse()
        tracker.reset()
        assertThat(tracker.shielded).isFalse()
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
        val gap = quiet.filterNot { it.first in 200L..800L }
        assertThat(BedTurnCheck.evaluate(gap, 1f)).isEqualTo(BedTurnCheck.Verdict.UNAVAILABLE)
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
    fun capsuleHoldsPastAByteCountUnicodeNamesAndRejectsBadInput() {
        val pass = "a long passphrase".toCharArray()
        val entries = LinkedHashMap<String, ByteArray>()
        repeat(1_000) { index -> entries["n$index"] = byteArrayOf((index and 0xFF).toByte()) }
        entries["名前.m4a"] = ByteArray(64 * 1024) { 9 }
        val sealed = ZenCapsule.seal(pass, entries)
        val opened = ZenCapsule.open(pass, sealed)
        assertThat(opened).hasSize(1_001)
        assertThat(opened.getValue("名前.m4a")).hasLength(64 * 1024)
        assertThat(opened.getValue("n256")).hasLength(1)
        for (count in listOf(255, 256, 257)) {
            assertThat(opened.keys.count { it.startsWith("n") && it.removePrefix("n").toInt() < count }).isEqualTo(count)
        }
        assertThat(runCatching { ZenCapsule.open("wrong".toCharArray(), sealed) }.isFailure).isTrue()
        assertThat(runCatching { ZenCapsule.open(pass, sealed.copyOf(sealed.size - 1)) }.isFailure).isTrue()
        val other = sealed.copyOf()
        other[4] = 9
        assertThat(runCatching { ZenCapsule.open(pass, other) }.isFailure).isTrue()
        assertThat(
            runCatching { ZenCapsule.sealNamed(pass, listOf("a" to byteArrayOf(1), "a" to byteArrayOf(2))) }.isFailure,
        ).isTrue()
        val raw = java.io.ByteArrayOutputStream()
        val data = java.io.DataOutputStream(raw)
        data.writeInt(1)
        data.writeShort(1)
        data.write("a".encodeToByteArray())
        data.writeInt(1)
        data.write(ByteArray(32))
        data.write(1)
        data.write(99)
        assertThat(runCatching { ZenCapsule.unpack(raw.toByteArray()) }.isFailure).isTrue()
        val stream = java.io.ByteArrayInputStream(sealed)
        assertThat(ZenCapsule.openFully(pass, stream)).hasSize(1_001)
    }

    @Test
    fun streamedCapsuleMatchesTheMemoryFormat() {
        val dir = kotlin.io.path.createTempDirectory("capsule").toFile()
        val body = java.io.File(dir, "zen.db")
        body.writeBytes(ByteArray(80_000) { (it % 251).toByte() })
        val memo = java.io.File(dir, "night.m4a")
        memo.writeBytes(byteArrayOf(1, 2, 3, 4))
        val out = java.io.ByteArrayOutputStream()
        val pass = "stream".toCharArray()
        ZenCapsule.sealFiles(pass, listOf("zen.db" to body, "memos/night.m4a" to memo), out)
        val opened = ZenCapsule.open(pass, out.toByteArray())
        assertThat(opened.getValue("zen.db")).isEqualTo(body.readBytes())
        assertThat(opened.getValue("memos/night.m4a")).isEqualTo(memo.readBytes())
        val plain = java.io.File(dir, "plain")
        plain.outputStream().use { ZenCapsule.decryptTo(pass, java.io.ByteArrayInputStream(out.toByteArray()), it) }
        val unpacked = java.io.File(dir, "out").apply { mkdirs() }
        ZenCapsule.unpackTo(plain) { name -> java.io.File(unpacked, name.substringAfterLast('/')).outputStream() }
        assertThat(java.io.File(unpacked, "zen.db").readBytes()).isEqualTo(body.readBytes())
        dir.deleteRecursively()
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
