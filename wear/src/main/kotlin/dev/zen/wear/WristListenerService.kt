package dev.zen.wear

import android.content.Context
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import kotlinx.coroutines.launch

/** Messages from the phone. Each is handled at once; sampling moves into [WristNightService]. */
class WristListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        when (event.path) {
            WristProtocol.QUERY_STATE -> WristNightService.sample(this)

            WristProtocol.STOP_SAMPLING -> WristNightService.stopSampling(this)

            WristProtocol.GHOST_TAP -> handleGhostTap(this, event.sourceNodeId, WristProtocol.decodePulse(event.data))

            WristProtocol.TAP_RESULT ->
                WristProtocol.decodeTapResult(event.data)?.let { result ->
                    WristRuntime.onTapResult(result)
                    WristVibes(this).play(WristFeedback.tapAnswer(result))
                }
        }
    }

    companion object {
        /**
         * A Ghost Chime pulse for the wrist. A watch on its charger would only buzz the puck, so it
         * tells the phone instead, and a wrist-only night rings at the bedside after all.
         * Returns `true` when the pulse was declined.
         */
        internal fun handleGhostTap(
            context: Context,
            fromNode: String,
            pulseIndex: Int,
            link: WristLink = WristRuntime.link(context),
            play: (List<WristPulse>) -> Unit = { WristVibes(context).play(it) },
        ): Boolean {
            if (!WristRuntime.isCharging(context)) {
                play(WristFeedback.ghostTap(pulseIndex))
                return false
            }
            WristRuntime.scope.launch { link.reply(fromNode, WristProtocol.GHOST_TAP_DECLINED, WristProtocol.encodePulse(pulseIndex)) }
            return true
        }
    }
}
