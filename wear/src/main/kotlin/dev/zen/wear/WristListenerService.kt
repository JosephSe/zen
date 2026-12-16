package dev.zen.wear

import android.content.Context
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dev.zen.core.wrist.QuietMessage
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Messages from the phone, gated by [WristLink.acceptIncoming] (plan 0004 U1.1). Non-qualified or
 * strict-offline-blocked Data Layer payloads and replies are dropped before touching sensors or haptics.
 */
class WristListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val link = WristRuntime.link(this)
        if (!link.transportAvailable) return
        val path = event.path
        val node = event.sourceNodeId
        val data = event.data
        WristRuntime.scope.launch {
            if (!link.acceptIncoming(node)) return@launch
            when (path) {
                QuietMessage.START -> QuietWatch.receive(applicationContext, node, data, link)

                QuietMessage.STOP -> withContext(Dispatchers.Main) { QuietWatch.stop(data.decodeToString()) }

                WristProtocol.QUERY_STATE -> WristNightService.sample(this@WristListenerService, link)

                WristProtocol.STOP_SAMPLING -> WristNightService.stopSampling(this@WristListenerService)

                WristProtocol.GHOST_TAP -> handleGhostTap(this@WristListenerService, node, WristProtocol.decodePulse(data), link)

                WristProtocol.HANDSHAKE_ACK -> WristProtocol.decodeHandshakeAck(data)?.let { WristRuntime.onHandshakeAck(it) }

                WristProtocol.PRACTICE_RECEIPT ->
                    WristProtocol.decodePracticeReceipt(data)?.let { receipt ->
                        WristRuntime.onPracticeReceipt(receipt)
                        val mapped = WristRuntime.mapReceiptToTapResult(receipt)
                        WristVibes(this@WristListenerService).playFeather(WristFeedback.tapAnswer(mapped))
                    }

                WristProtocol.TAP_RESULT ->
                    WristProtocol.decodeTapResult(data)?.let { result ->
                        WristRuntime.onTapResult(result)
                        WristVibes(this@WristListenerService).play(WristFeedback.tapAnswer(result))
                    }
            }
        }
    }

    companion object {
        /**
         * A Ghost Chime pulse for the wrist. A watch on its charger would only buzz the puck, so it
         * tells the phone instead, and a wrist-only night rings at the bedside after all.
         * Returns `true` when the pulse was declined or blocked by the sovereignty transport policy.
         */
        internal fun handleGhostTap(
            context: Context,
            fromNode: String,
            pulseIndex: Int,
            link: WristLink = WristRuntime.link(context),
            play: (List<WristPulse>) -> Unit = { WristVibes(context).playFeather(it) },
        ): Boolean {
            if (!link.transportAvailable) return true
            if (!WristRuntime.isCharging(context)) {
                play(WristFeedback.ghostTap(pulseIndex))
                return false
            }
            WristRuntime.scope.launch {
                if (link.acceptIncoming(fromNode)) {
                    link.reply(fromNode, WristProtocol.GHOST_TAP_DECLINED, WristProtocol.encodePulse(pulseIndex))
                }
            }
            return true
        }
    }
}
