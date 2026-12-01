package dev.zen.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dev.zen.core.wrist.WristProtocol

/** Messages from the phone. Each is handled at once; sampling moves into [WristNightService]. */
class WristListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        when (event.path) {
            WristProtocol.QUERY_STATE -> WristNightService.sample(this)

            WristProtocol.STOP_SAMPLING -> WristNightService.stopSampling(this)

            WristProtocol.GHOST_TAP -> WristVibes(this).play(WristFeedback.ghostTap(WristProtocol.decodePulse(event.data)))

            WristProtocol.TAP_RESULT ->
                WristProtocol.decodeTapResult(event.data)?.let { result ->
                    WristRuntime.onTapResult(result)
                    WristVibes(this).play(WristFeedback.tapAnswer(result))
                }
        }
    }
}
