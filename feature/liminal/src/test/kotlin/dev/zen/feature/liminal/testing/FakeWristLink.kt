package dev.zen.feature.liminal.testing

import dev.zen.core.wrist.WristLink

/** Records what the phone sends; [reachable] decides whether a watch accepts it. */
class FakeWristLink(
    var reachable: Boolean = true,
) : WristLink {
    val sent = mutableListOf<Pair<String, String>>()

    val paths: List<String> get() = sent.map { it.first }

    override suspend fun reachable(): Boolean = reachable

    override suspend fun send(path: String, payload: ByteArray): Boolean {
        if (!reachable) return false
        sent += path to payload.decodeToString()
        return true
    }

    override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean = send(path, payload)
}
