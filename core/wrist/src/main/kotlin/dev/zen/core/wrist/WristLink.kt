package dev.zen.core.wrist

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Sovereignty gate for Wearable Data Layer transport (plan 0004 §0.2 gates 6–7, U1.1).
 *
 * Play Services Wearable Data Layer can route messages through Google-hosted network nodes when WAN
 * radios are active on either peer. Until an enforceable Bluetooth-only guarantee exists, sovereign
 * releases run [STRICT_OFFLINE_BLOCKED], failing closed on all outgoing sends, replies, and incoming
 * payload acceptance.
 */
enum class WristTransportPolicy {
    /** Blocks all outgoing Data Layer queries, sends, replies, and incoming payload acceptance. */
    STRICT_OFFLINE_BLOCKED,

    /**
     * Separately gated local engineering trial (WAN radios isolated on both devices, Bluetooth active):
     * restricts discovery, sends, replies, and incoming messages strictly to `node.isNearby == true` peers.
     */
    NEARBY_ISOLATED_TRIAL,
}

/**
 * One side of the phone ↔ watch link. Every call returns `false` instead of throwing when the peer
 * is missing, out of range, blocked by [WristTransportPolicy], or the Data Layer is unavailable.
 */
interface WristLink {
    /** Whether the current sovereignty policy permits local companion transport at all. */
    val transportAvailable: Boolean
        get() = true

    /** Whether a qualified peer with the other app installed is reachable right now. */
    suspend fun reachable(): Boolean

    /** Sends to every qualified reachable peer; `true` when at least one accepted it. */
    suspend fun send(path: String, payload: ByteArray = ByteArray(0)): Boolean

    /** Answers the qualified node a message came from. */
    suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean

    /** Whether an incoming Data Layer message from [nodeId] may be accepted under the active policy. */
    suspend fun acceptIncoming(nodeId: String): Boolean = transportAvailable
}

/**
 * Shared sovereignty adapter wrapping a raw [WristLink] so every send, reply, discovery query, and
 * incoming listener path enforces [policy] in one place.
 */
class SovereignWristLink(
    private val delegate: WristLink,
    val policy: WristTransportPolicy = WristTransportPolicy.STRICT_OFFLINE_BLOCKED,
    private val isNearbyPeer: suspend (String) -> Boolean = { false },
) : WristLink {
    override val transportAvailable: Boolean
        get() = policy != WristTransportPolicy.STRICT_OFFLINE_BLOCKED

    override suspend fun reachable(): Boolean {
        if (!transportAvailable) return false
        return delegate.reachable()
    }

    override suspend fun send(path: String, payload: ByteArray): Boolean {
        if (!transportAvailable) return false
        return delegate.send(path, payload)
    }

    override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean {
        if (!transportAvailable) return false
        if (nodeId.isBlank() || !isNearbyPeer(nodeId)) return false
        return delegate.reply(nodeId, path, payload)
    }

    override suspend fun acceptIncoming(nodeId: String): Boolean {
        if (!transportAvailable) return false
        if (nodeId.isBlank()) return false
        return isNearbyPeer(nodeId)
    }
}

/**
 * [WristLink] backed by Wearable Data Layer `MessageClient`, wrapped by [SovereignWristLink].
 *
 * Defaults to [WristTransportPolicy.STRICT_OFFLINE_BLOCKED] so stock builds never transmit or accept
 * payloads over a cloud-capable Data Layer path. Even when explicitly instantiated with
 * [WristTransportPolicy.NEARBY_ISOLATED_TRIAL], only `node.isNearby == true` peers are ever addressed.
 */
class GmsWristLink(
    context: Context,
    private val peerCapability: String,
    val policy: WristTransportPolicy = WristTransportPolicy.STRICT_OFFLINE_BLOCKED,
) : WristLink {
    private val appContext = context.applicationContext ?: context

    private val rawTransport =
        object : WristLink {
            private val capabilities by lazy { Wearable.getCapabilityClient(appContext) }
            private val messages by lazy { Wearable.getMessageClient(appContext) }

            override suspend fun reachable(): Boolean = nearbyPeers().isNotEmpty()

            override suspend fun send(path: String, payload: ByteArray): Boolean {
                var sent = false
                for (node in nearbyPeers()) {
                    val delivered =
                        call("send $path") {
                            messages.sendMessage(node, path, payload)
                        } != null
                    if (delivered) sent = true
                }
                return sent
            }

            override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean = call("reply $path") {
                messages.sendMessage(nodeId, path, payload)
            } != null
        }

    private val sovereign =
        SovereignWristLink(
            delegate = rawTransport,
            policy = policy,
            isNearbyPeer = ::isNearbyNode,
        )

    override val transportAvailable: Boolean
        get() = sovereign.transportAvailable

    override suspend fun reachable(): Boolean = sovereign.reachable()

    override suspend fun send(path: String, payload: ByteArray): Boolean = sovereign.send(path, payload)

    override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean = sovereign.reply(nodeId, path, payload)

    override suspend fun acceptIncoming(nodeId: String): Boolean = sovereign.acceptIncoming(nodeId)

    private suspend fun nearbyPeers(): List<String> {
        val info =
            call("find peers") {
                Wearable.getCapabilityClient(appContext).getCapability(peerCapability, CapabilityClient.FILTER_REACHABLE)
            } ?: return emptyList()
        return info.nodes.filter { it.isNearby }.map { it.id }
    }

    private suspend fun isNearbyNode(nodeId: String): Boolean {
        val capabilityNodes = nearbyPeers()
        if (nodeId in capabilityNodes) return true
        val connected =
            call("check nearby node") {
                Wearable.getNodeClient(appContext).connectedNodes
            } ?: return false
        return connected.any { it.id == nodeId && it.isNearby }
    }

    /** Runs one Data Layer call; `null` on any failure or after [TIMEOUT_MS]. */
    private suspend fun <T : Any> call(what: String, task: () -> Task<T>): T? = try {
        withTimeoutOrNull(TIMEOUT_MS) { task().awaitOrNull() }
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught") e: RuntimeException,
    ) {
        // No Play services, no Wearable API on this device, or a dead binder.
        Log.w(TAG, "Wrist link could not $what", e)
        null
    }

    private suspend fun <T : Any> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { cont ->
        addOnCompleteListener { done ->
            if (!done.isSuccessful) Log.w(TAG, "Wrist link call failed", done.exception)
            cont.resume(if (done.isSuccessful) done.result else null)
        }
    }

    private companion object {
        const val TAG = "ZenWristLink"
        const val TIMEOUT_MS = 5_000L
    }
}
