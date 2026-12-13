package dev.zen.core.wrist

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WristProtocolTest {
    @Test
    fun enumsRoundTrip_andGarbageDecodesToNull() {
        WristVerdict.entries.forEach { assertThat(WristProtocol.decodeVerdict(WristProtocol.encode(it))).isEqualTo(it) }
        WristTapResult.entries.forEach { assertThat(WristProtocol.decodeTapResult(WristProtocol.encode(it))).isEqualTo(it) }
        assertThat(WristProtocol.decodeVerdict("MAYBE".toByteArray())).isNull()
        assertThat(WristProtocol.decodeTapResult(ByteArray(0))).isNull()
    }

    @Test
    fun ghostTapPulse_roundTrips_andClampsToTheLadder() {
        assertThat(WristProtocol.decodePulse(WristProtocol.encodePulse(2))).isEqualTo(2)
        assertThat(WristProtocol.decodePulse(WristProtocol.encodePulse(9))).isEqualTo(2)
        assertThat(WristProtocol.decodePulse("x".toByteArray())).isEqualTo(0)
    }

    @Test
    fun verdicts_areFreshOnlyAfterTheyWereAskedFor_andForAFewMinutes() {
        val verdicts = WristVerdicts()
        verdicts.record(WristVerdict.FIRE_NOW, atElapsed = 1_000L)

        assertThat(verdicts.fresh(nowElapsed = 2_000L, notBefore = 0L)).isEqualTo(WristVerdict.FIRE_NOW)
        // Asked again later: the old answer does not count.
        assertThat(verdicts.fresh(nowElapsed = 2_000L, notBefore = 1_500L)).isNull()
        // Stale.
        assertThat(verdicts.fresh(nowElapsed = 1_000L + WristVerdicts.MAX_AGE_MS + 1, notBefore = 0L)).isNull()

        verdicts.clear()
        assertThat(verdicts.fresh(nowElapsed = 2_000L, notBefore = 0L)).isNull()
    }

    @Test
    fun aWristTapGoesToTheFeatureWithSomethingRunning() = runTest {
        val idle = WristTapHandler { null }
        val night = WristTapHandler { WristTapResult.BOOKMARKED }

        assertThat(WristTapHandler.route(listOf(idle, night))).isEqualTo(WristTapResult.BOOKMARKED)
        assertThat(WristTapHandler.route(listOf(idle))).isEqualTo(WristTapResult.IGNORED)
        assertThat(WristTapHandler.route(emptyList())).isEqualTo(WristTapResult.IGNORED)
    }

    @Test
    fun handshakeAndPracticeInputReceipt_roundTripAndRouteSafely() = runTest {
        val handshake = WristHandshake(protocolVersion = WristProtocol.PROTOCOL_VERSION, practiceToken = "tok-1", stageInstanceId = "0:1", mode = "COUNT_SIT")
        assertThat(WristProtocol.decodeHandshake(WristProtocol.encodeHandshake(handshake))).isEqualTo(handshake)

        val ack = WristHandshakeAck(protocolVersion = WristProtocol.PROTOCOL_VERSION, accepted = true, reason = "COUNT_SIT", practiceToken = "tok-1", stageInstanceId = "0:1")
        assertThat(WristProtocol.decodeHandshakeAck(WristProtocol.encodeHandshakeAck(ack))).isEqualTo(ack)

        val input = WristPracticeInput(
            protocolVersion = WristProtocol.PROTOCOL_VERSION,
            practiceToken = "tok|1\\a",
            stageInstanceId = "0:1",
            eventId = "wear:7",
            kind = "COUNT_TAP",
            sourceSequence = 7L,
            sourceBootId = 1,
            ageMs = 15L,
        )
        val decodedInput = WristProtocol.decodePracticeInput(WristProtocol.encodePracticeInput(input))
        assertThat(decodedInput).isEqualTo(input)

        val receipt = WristPracticeReceipt(
            protocolVersion = WristProtocol.PROTOCOL_VERSION,
            practiceToken = "tok|1\\a",
            eventId = "wear:7",
            sourceSequence = 7L,
            status = "APPLIED",
            detail = "BEAD",
            timingUncertain = false,
        )
        assertThat(WristProtocol.decodePracticeReceipt(WristProtocol.encodePracticeReceipt(receipt))).isEqualTo(receipt)

        val handler =
            object : WristTapHandler {
                override suspend fun onWristTap(): WristTapResult? = null

                override suspend fun onPracticeInput(input: WristPracticeInput): WristPracticeReceipt = receipt
            }
        val routed = WristTapHandler.routePracticeInput(listOf(WristTapHandler { null }, handler), input)
        assertThat(routed).isEqualTo(receipt)
    }
}
