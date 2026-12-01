package dev.zen.app.wrist

import android.os.PowerManager
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.Clock
import dev.zen.core.wrist.WristCueDeclineHandler
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristTapHandler
import dev.zen.core.wrist.WristVerdicts
import kotlinx.coroutines.CoroutineScope
import javax.inject.Inject

/**
 * Messages from the Pixel Watch (plan 0003 K5): REM verdicts are stored for the Liminal gate to read;
 * a screen tap goes to whichever practice is running, and the watch is told what it did.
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
        when (event.path) {
            WristProtocol.VERDICT -> WristProtocol.decodeVerdict(event.data)?.let { verdicts.record(it, clock.elapsedRealtime()) }

            WristProtocol.GHOST_TAP_DECLINED -> {
                val pulse = WristProtocol.decodePulse(event.data)
                appScope.launchHoldingWakeLock(power(), WAKE_LOCK_TAG, HANDLING_MAX_MS) {
                    declineHandlers.forEach { it.onGhostTapDeclined(pulse) }
                }
            }

            // Handled off this callback (restoring a night takes a database read), so the phone is kept awake until done.
            WristProtocol.TAP -> {
                val node = event.sourceNodeId
                appScope.launchHoldingWakeLock(power(), WAKE_LOCK_TAG, HANDLING_MAX_MS) {
                    val result = WristTapHandler.route(tapHandlers)
                    link.reply(node, WristProtocol.TAP_RESULT, WristProtocol.encode(result))
                }
            }
        }
    }

    private fun power(): PowerManager? = getSystemService(PowerManager::class.java)

    private companion object {
        const val WAKE_LOCK_TAG = "zen:wrist-message"

        /** Restoring a practice and answering the watch; a stuck handler never holds the phone longer. */
        const val HANDLING_MAX_MS = 15_000L
    }
}
