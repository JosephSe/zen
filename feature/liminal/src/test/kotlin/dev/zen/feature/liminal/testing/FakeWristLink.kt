package dev.zen.feature.liminal.testing

import dev.zen.core.wrist.WristLink
import kotlinx.coroutines.delay

/** Records what the phone sends; [reachable] decides whether a watch accepts it. */
class FakeWristLink(
    var reachable: Boolean = true,
) : WristLink {
    val sent = mutableListOf<Pair<String, String>>()

    val paths: List<String> get() = sent.map { it.first }

    override suspend fun reachable(): Boolean = reachable

    /** How long each send takes on the Bluetooth hop, by path. */
    var latencyMs: (String) -> Long = { 0L }

    override suspend fun send(path: String, payload: ByteArray): Boolean {
        latencyMs(path).takeIf { it > 0 }?.let { delay(it) }
        if (!reachable) return false
        sent += path to payload.decodeToString()
        return true
    }

    override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean = send(path, payload)
}
