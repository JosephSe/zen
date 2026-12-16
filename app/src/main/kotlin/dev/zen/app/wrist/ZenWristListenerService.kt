package dev.zen.app.wrist

import android.os.PowerManager
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.Clock
import dev.zen.core.wrist.QuietMessage
import dev.zen.core.wrist.WristCueDeclineHandler
import dev.zen.core.wrist.WristHandshakeAck
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristPracticeReceipt
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristTapHandler
import dev.zen.core.wrist.WristVerdicts
import kotlinx.coroutines.CoroutineScope
import javax.inject.Inject

/**
 * Messages from the Pixel Watch (plan 0003 K5, gated by plan 0004 U1.1): every incoming payload is
 * verified against [WristLink.acceptIncoming] before recording verdicts, routing taps, or replying.
 */
@AndroidEntryPoint
class ZenWristListenerService : WearableListenerService() {
    @Inject lateinit var verdicts: WristVerdicts

    @Inject lateinit var tapHandlers: Set<@JvmSuppressWildcards WristTapHandler>

    @Inject lateinit var declineHandlers: Set<@JvmSuppressWildcards WristCueDeclineHandler>

    @Inject lateinit var link: WristLink

    @Inject lateinit var clock: Clock

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    override fun onMessageReceived(event: MessageEvent) {
        if (!link.transportAvailable) return
        val path = event.path
        val node = event.sourceNodeId
        val data = event.data
        appScope.launchHoldingWakeLock(power(), WAKE_LOCK_TAG, HANDLING_MAX_MS) {
            dispatchIncoming(
                path = path,
                sourceNodeId = node,
                data = data,
                link = link,
                verdicts = verdicts,
                clock = clock,
                tapHandlers = tapHandlers,
                declineHandlers = declineHandlers,
            )
        }
    }

    private fun power(): PowerManager? = getSystemService(PowerManager::class.java)

    internal companion object {
        const val WAKE_LOCK_TAG = "zen:wrist-message"

        /** Restoring a practice and answering the watch; a stuck handler never holds the phone longer. */
        const val HANDLING_MAX_MS = 15_000L

        internal suspend fun dispatchIncoming(
            path: String,
            sourceNodeId: String,
            data: ByteArray,
            link: WristLink,
            verdicts: WristVerdicts,
            clock: Clock,
            tapHandlers: Iterable<WristTapHandler>,
            declineHandlers: Iterable<WristCueDeclineHandler>,
        ) {
            if (!link.acceptIncoming(sourceNodeId)) return
            when (path) {
                QuietMessage.RESULT -> QuietMessage.result(data)?.let { verdicts.quiet.value = it }

                WristProtocol.VERDICT ->
                    WristProtocol.decodeVerdict(data)?.let { verdicts.record(it, clock.elapsedRealtime()) }

                WristProtocol.GHOST_TAP_DECLINED -> {
                    val pulse = WristProtocol.decodePulse(data)
                    declineHandlers.forEach { it.onGhostTapDeclined(pulse) }
                }

                WristProtocol.TAP -> {
                    val result = WristTapHandler.route(tapHandlers)
                    link.reply(sourceNodeId, WristProtocol.TAP_RESULT, WristProtocol.encode(result))
                }

                WristProtocol.HANDSHAKE -> {
                    val request = WristProtocol.decodeHandshake(data)
                    val ack =
                        if (request == null) {
                            WristHandshakeAck(
                                protocolVersion = WristProtocol.PROTOCOL_VERSION,
                                accepted = false,
                                reason = WristProtocol.REASON_UNSUPPORTED_VERSION,
                            )
                        } else {
                            WristTapHandler.handshake(tapHandlers, request)
                        }
                    link.reply(sourceNodeId, WristProtocol.HANDSHAKE_ACK, WristProtocol.encodeHandshakeAck(ack))
                }

                WristProtocol.PRACTICE_INPUT -> {
                    val input = WristProtocol.decodePracticeInput(data)
                    val receipt =
                        if (input == null) {
                            WristPracticeReceipt(
                                protocolVersion = WristProtocol.PROTOCOL_VERSION,
                                practiceToken = "",
                                eventId = "",
                                sourceSequence = 0L,
                                status = WristProtocol.REASON_UNSUPPORTED_VERSION,
                                detail = WristProtocol.REASON_UNSUPPORTED_VERSION,
                            )
                        } else {
                            WristTapHandler.routePracticeInput(tapHandlers, input)
                        }
                    link.reply(sourceNodeId, WristProtocol.PRACTICE_RECEIPT, WristProtocol.encodePracticeReceipt(receipt))
                }
            }
        }
    }
}
