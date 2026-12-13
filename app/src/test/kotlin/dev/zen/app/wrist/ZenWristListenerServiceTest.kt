package dev.zen.app.wrist

import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import dev.zen.core.wrist.SovereignWristLink
import dev.zen.core.wrist.WristCueDeclineHandler
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristTapHandler
import dev.zen.core.wrist.WristTapResult
import dev.zen.core.wrist.WristTransportPolicy
import dev.zen.core.wrist.WristVerdict
import dev.zen.core.wrist.WristVerdicts
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ZenWristListenerServiceTest {
    private class StubRawLink : WristLink {
        val replies = mutableListOf<Triple<String, String, String>>()

        override suspend fun reachable(): Boolean = true

        override suspend fun send(path: String, payload: ByteArray): Boolean = true

        override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean {
            replies += Triple(nodeId, path, payload.decodeToString())
            return true
        }
    }

    @Test
    fun strictOfflineBlocked_dropsVerdictDeclineAndTapWithoutMutatingStateOrReplying() = runTest {
        val raw = StubRawLink()
        val blocked = SovereignWristLink(raw, WristTransportPolicy.STRICT_OFFLINE_BLOCKED) { true }
        val verdicts = WristVerdicts()
        val clock = FakeClock(initialElapsedRealtimeMs = 5_000L)
        var taps = 0
        var declines = 0

        ZenWristListenerService.dispatchIncoming(
            path = WristProtocol.VERDICT,
            sourceNodeId = "watch-1",
            data = WristProtocol.encode(WristVerdict.FIRE_NOW),
            link = blocked,
            verdicts = verdicts,
            clock = clock,
            tapHandlers = listOf(
                WristTapHandler {
                    taps++
                    WristTapResult.BEAD
                },
            ),
            declineHandlers = listOf(WristCueDeclineHandler { declines++ }),
        )
        ZenWristListenerService.dispatchIncoming(
            path = WristProtocol.TAP,
            sourceNodeId = "watch-1",
            data = ByteArray(0),
            link = blocked,
            verdicts = verdicts,
            clock = clock,
            tapHandlers = listOf(
                WristTapHandler {
                    taps++
                    WristTapResult.BEAD
                },
            ),
            declineHandlers = listOf(WristCueDeclineHandler { declines++ }),
        )
        ZenWristListenerService.dispatchIncoming(
            path = WristProtocol.GHOST_TAP_DECLINED,
            sourceNodeId = "watch-1",
            data = WristProtocol.encodePulse(1),
            link = blocked,
            verdicts = verdicts,
            clock = clock,
            tapHandlers = listOf(
                WristTapHandler {
                    taps++
                    WristTapResult.BEAD
                },
            ),
            declineHandlers = listOf(WristCueDeclineHandler { declines++ }),
        )

        assertThat(verdicts.fresh(nowElapsed = 5_100L, notBefore = 0L)).isNull()
        assertThat(taps).isEqualTo(0)
        assertThat(declines).isEqualTo(0)
        assertThat(raw.replies).isEmpty()
    }

    @Test
    fun nearbyIsolatedTrial_rejectsRemoteCloudNode_andAcceptsNearbyNode() = runTest {
        val raw = StubRawLink()
        val trial = SovereignWristLink(raw, WristTransportPolicy.NEARBY_ISOLATED_TRIAL) { it == "nearby-watch" }
        val verdicts = WristVerdicts()
        val clock = FakeClock(initialElapsedRealtimeMs = 5_000L)
        var taps = 0

        ZenWristListenerService.dispatchIncoming(
            path = WristProtocol.TAP,
            sourceNodeId = "cloud-node",
            data = ByteArray(0),
            link = trial,
            verdicts = verdicts,
            clock = clock,
            tapHandlers = listOf(
                WristTapHandler {
                    taps++
                    WristTapResult.BOOKMARKED
                },
            ),
            declineHandlers = emptyList(),
        )
        assertThat(taps).isEqualTo(0)
        assertThat(raw.replies).isEmpty()

        ZenWristListenerService.dispatchIncoming(
            path = WristProtocol.TAP,
            sourceNodeId = "nearby-watch",
            data = ByteArray(0),
            link = trial,
            verdicts = verdicts,
            clock = clock,
            tapHandlers = listOf(
                WristTapHandler {
                    taps++
                    WristTapResult.BOOKMARKED
                },
            ),
            declineHandlers = emptyList(),
        )
        assertThat(taps).isEqualTo(1)
        assertThat(raw.replies).containsExactly(Triple("nearby-watch", WristProtocol.TAP_RESULT, "BOOKMARKED"))
    }
}
