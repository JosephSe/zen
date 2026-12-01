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
 * One side of the phone ↔ watch link. Every call returns `false` instead of throwing when the peer
 * is missing, out of range or the Data Layer is unavailable, so callers fall back on their own.
 */
interface WristLink {
    /** Whether a peer with the other app installed is reachable right now. */
    suspend fun reachable(): Boolean

    /** Sends to every reachable peer; `true` when at least one accepted it. */
    suspend fun send(path: String, payload: ByteArray = ByteArray(0)): Boolean

    /** Answers the node a message came from. */
    suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean
}

/**
 * [WristLink] over Bluetooth with the Wearable Data Layer `MessageClient` (no network). Peers are
 * found by [peerCapability], which only the other Zen app declares.
 */
class GmsWristLink(
    context: Context,
    private val peerCapability: String,
) : WristLink {
    private val capabilities = Wearable.getCapabilityClient(context)
    private val messages = Wearable.getMessageClient(context)

    override suspend fun reachable(): Boolean = peers().isNotEmpty()

    override suspend fun send(path: String, payload: ByteArray): Boolean {
        var sent = false
        for (node in peers()) {
            if (reply(node, path, payload)) sent = true
        }
        return sent
    }

    override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean = call("send $path") {
        messages.sendMessage(nodeId, path, payload)
    } != null

    private suspend fun peers(): List<String> {
        val info = call("find peers") { capabilities.getCapability(peerCapability, CapabilityClient.FILTER_REACHABLE) } ?: return emptyList()
        // The nearest (Bluetooth) node first.
        return info.nodes.sortedByDescending { it.isNearby }.map { it.id }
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
