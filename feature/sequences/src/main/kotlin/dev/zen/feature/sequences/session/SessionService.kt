package dev.zen.feature.sequences.session

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import dagger.hilt.android.AndroidEntryPoint
import dev.zen.core.audio.BellPlayer
import dev.zen.core.common.Clock
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.scheduling.WallClockEvents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * `specialUse` foreground service that keeps the process at foreground priority for the whole
 * sit and shows the chronometer notification (plan §6.2.2, §6.4). After the final transition it
 * "rings out": it stays in the foreground until the bell has decayed (25 s cap) so Android never
 * freezes the process mid-gong.
 */
@AndroidEntryPoint
class SessionService : Service() {
    @Inject lateinit var controller: SessionController

    @Inject lateinit var bellPlayer: BellPlayer

    @Inject lateinit var clock: Clock

    @Inject lateinit var settingsRepository: SettingsRepository

    @Inject lateinit var wallClockEvents: WallClockEvents

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: SessionNotifications
    private var ringingOut = false

    override fun onCreate() {
        super.onCreate()
        notifications = SessionNotifications(this)
        notifications.ensureChannel()
        // Must be foreground within 5 s of startForegroundService(); post a placeholder at once.
        showForeground(notifications.placeholder())
        observeSession()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> scope.launch { controller.pause() }
            ACTION_RESUME -> scope.launch { controller.resume() }
            ACTION_END -> scope.launch { controller.end() }
            ACTION_SKIP -> scope.launch { controller.skip() }
        }
        if (controller.session.value == null) {
            scope.launch {
                controller.restoreIfNeeded()
                if (controller.session.value == null && !ringingOut) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun observeSession() {
        scope.launch {
            controller.session
                .combine(wallClockEvents.shifts.onStart { emit(Unit) }) { session, _ -> session }
                .collect { session ->
                    when {
                        ringingOut -> Unit
                        session == null -> stopSelf()
                        session.runtime.isFinished -> ringOut(model(session))
                        else -> showForeground(notifications.ongoing(model(session)))
                    }
                }
        }
    }

    private fun ringOut(finalModel: SessionNotificationModel) {
        ringingOut = true
        scope.launch {
            withTimeoutOrNull(RING_OUT_CAP_MS) {
                // Give the final bell a moment to start, then wait for every strike to decay.
                delay(BELL_START_GRACE_MS)
                bellPlayer.isPlaying.first { playing -> !playing }
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            if (settingsRepository.settings.first().showCompletionNotification) notifications.postCompletion(finalModel)
            stopSelf()
        }
    }

    private fun model(session: ActiveSession) = SessionNotificationModel.from(session.runtime, clock.elapsedRealtime(), clock.currentTimeMillis())

    /** Re-posting through startForeground also updates the notification without needing POST_NOTIFICATIONS. */
    private fun showForeground(notification: android.app.Notification) {
        startForeground(SessionNotifications.ONGOING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    companion object {
        const val ACTION_PAUSE = "dev.zen.session.action.PAUSE"
        const val ACTION_RESUME = "dev.zen.session.action.RESUME"
        const val ACTION_END = "dev.zen.session.action.END"
        const val ACTION_SKIP = "dev.zen.session.action.SKIP"

        const val RING_OUT_CAP_MS = 25_000L
        private const val BELL_START_GRACE_MS = 500L
    }
}
