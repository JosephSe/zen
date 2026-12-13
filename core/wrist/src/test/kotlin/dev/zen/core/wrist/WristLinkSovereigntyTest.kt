package dev.zen.core.wrist

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WristLinkSovereigntyTest {
    private class RecordingRawLink(
        private val isReachable: Boolean = true,
    ) : WristLink {
        var reachableCalls = 0
        val sends = mutableListOf<Pair<String, String>>()
        val replies = mutableListOf<Triple<String, String, String>>()

        override suspend fun reachable(): Boolean {
            reachableCalls++
            return isReachable
        }

        override suspend fun send(path: String, payload: ByteArray): Boolean {
            sends += path to payload.decodeToString()
            return true
        }

        override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean {
            replies += Triple(nodeId, path, payload.decodeToString())
            return true
        }
    }

    @Test
    fun strictOfflineBlocked_blocksReachableSendReplyAndIncomingWithoutTouchingDelegate() = runTest {
        val raw = RecordingRawLink()
        val link =
            SovereignWristLink(
                delegate = raw,
                policy = WristTransportPolicy.STRICT_OFFLINE_BLOCKED,
                isNearbyPeer = { true },
            )

        assertThat(link.transportAvailable).isFalse()
        assertThat(link.reachable()).isFalse()
        assertThat(link.send(WristProtocol.TAP)).isFalse()
        assertThat(link.reply("nearby-watch", WristProtocol.TAP_RESULT, WristProtocol.encode(WristTapResult.BEAD))).isFalse()
        assertThat(link.acceptIncoming("nearby-watch")).isFalse()

        assertThat(raw.reachableCalls).isEqualTo(0)
        assertThat(raw.sends).isEmpty()
        assertThat(raw.replies).isEmpty()
    }

    @Test
    fun nearbyIsolatedTrial_allowsNearbyNodes_andRejectsCloudRelayedOrBlankNodes() = runTest {
        val raw = RecordingRawLink()
        val link =
            SovereignWristLink(
                delegate = raw,
                policy = WristTransportPolicy.NEARBY_ISOLATED_TRIAL,
                isNearbyPeer = { nodeId -> nodeId == "nearby-bt" },
            )

        assertThat(link.transportAvailable).isTrue()
        assertThat(link.reachable()).isTrue()
        assertThat(link.send(WristProtocol.QUERY_STATE)).isTrue()

        // Remote / cloud-relayed node is rejected on both incoming and reply.
        assertThat(link.acceptIncoming("cloud-relay-node")).isFalse()
        assertThat(link.acceptIncoming("")).isFalse()
        assertThat(link.reply("cloud-relay-node", WristProtocol.TAP_RESULT, WristProtocol.encode(WristTapResult.BOOKMARKED))).isFalse()
        assertThat(raw.replies).isEmpty()

        // Qualified nearby Bluetooth peer succeeds.
        assertThat(link.acceptIncoming("nearby-bt")).isTrue()
        assertThat(link.reply("nearby-bt", WristProtocol.TAP_RESULT, WristProtocol.encode(WristTapResult.BOOKMARKED))).isTrue()
        assertThat(raw.replies).containsExactly(Triple("nearby-bt", WristProtocol.TAP_RESULT, "BOOKMARKED"))
    }
}
