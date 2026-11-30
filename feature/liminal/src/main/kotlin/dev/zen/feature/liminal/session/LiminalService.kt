package dev.zen.feature.liminal.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.zen.core.audio.BellPlayer
import dev.zen.core.scheduling.WallClockEvents
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.NightPhase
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
import java.util.Date
import javax.inject.Inject

/**
 * `specialUse` foreground service that keeps the process at foreground priority for the whole
 * night, so every exact alarm lands in a live process and each Ghost Chime plays to its end.
 * Its notification is silent and low-importance; once the night finishes it waits for the last
 * cue to fade (10 s cap) and stops.
 */
@AndroidEntryPoint
class LiminalService : Service() {
    @Inject lateinit var controller: LiminalController

    @Inject lateinit var bellPlayer: BellPlayer

    @Inject lateinit var wallClockEvents: WallClockEvents

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var manager: NotificationManager
    private var finishing = false

    override fun onCreate() {
        super.onCreate()
        manager = getSystemService(NotificationManager::class.java)
        ensureChannel()
        // Must be foreground within 5 s of startForegroundService(); post a placeholder at once.
        showForeground(baseBuilder().setContentTitle(getString(R.string.night_title)).build())
        observeNight()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_END) scope.launch { controller.end() }
        if (controller.night.value == null) {
            scope.launch {
                controller.restoreIfNeeded()
                if (controller.night.value == null && !finishing) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun observeNight() {
        scope.launch {
            controller.night
                .combine(wallClockEvents.shifts.onStart { emit(Unit) }) { night, _ -> night }
                .collect { night ->
                    when {
                        finishing -> Unit
                        night == null -> stopSelf()
                        night.runtime.isFinished -> finish()
                        else -> showForeground(ongoing(NightNotificationModel.from(night.runtime)))
                    }
                }
        }
    }

    private fun finish() {
        finishing = true
        scope.launch {
            withTimeoutOrNull(FADE_OUT_CAP_MS) {
                delay(CUE_START_GRACE_MS)
                bellPlayer.isPlaying.first { playing -> !playing }
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun ongoing(model: NightNotificationModel): Notification {
        val phase = getString(phaseLabel(model.phase))
        val next = model.nextCueWall
        val text = if (next != null && model.phase != NightPhase.WBTB_WAKE) getString(R.string.night_next_cue, phase, formatTime(next)) else phase
        return baseBuilder()
            .setContentTitle(getString(R.string.night_title))
            .setContentText(text)
            .setOngoing(true)
            .addAction(0, getString(R.string.night_action_end), endAction())
            .build()
    }

    private fun phaseLabel(phase: NightPhase): Int = when (phase) {
        NightPhase.CONDITIONING -> R.string.night_phase_conditioning
        NightPhase.SILENCE_GATE -> R.string.night_phase_silence_gate
        NightPhase.WBTB_WAKE -> R.string.night_phase_wake
        NightPhase.WBTB_BRIDGE -> R.string.night_phase_bridge
        NightPhase.REM_WINDOWS -> R.string.night_phase_rem_windows
        NightPhase.FINISHED -> R.string.night_phase_finished
    }

    private fun formatTime(wall: Long): String = DateFormat.getTimeFormat(this).format(Date(wall))

    private fun ensureChannel() {
        val channel =
            NotificationChannel(CHANNEL_ID, getString(R.string.night_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.night_channel_description)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        manager.createNotificationChannel(channel)
    }

    private fun baseBuilder(): NotificationCompat.Builder = NotificationCompat
        .Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setShowWhen(false)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setContentIntent(launchNightPendingIntent(this))

    private fun endAction(): PendingIntent = PendingIntent.getService(
        this,
        ACTION_END.hashCode(),
        endIntent(this),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Re-posting through startForeground also updates the notification without needing POST_NOTIFICATIONS. */
    private fun showForeground(notification: Notification) {
        startForeground(ONGOING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    companion object {
        const val ACTION_END = "dev.zen.liminal.action.END"
        const val CHANNEL_ID = "liminal_active"
        const val ONGOING_ID = 0x4E17
        private const val FADE_OUT_CAP_MS = 10_000L
        private const val CUE_START_GRACE_MS = 500L

        fun endIntent(context: Context): Intent = Intent(context, LiminalService::class.java).setAction(ACTION_END)
    }
}
