package dev.zen.feature.sequences.session

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.zen.core.common.DurationFormatter
import dev.zen.feature.sequences.R
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.loggedSeconds

/** Builds the `session_active` channel notifications (plan §6.4). */
internal class SessionNotifications(
    private val context: Context,
) {
    private val manager: NotificationManager = context.getSystemService(NotificationManager::class.java)

    fun ensureChannel() {
        val channel =
            NotificationChannel(CHANNEL_ID, context.getString(R.string.session_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.session_channel_description)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        manager.createNotificationChannel(channel)
    }

    fun placeholder(): Notification = baseBuilder()
        .setContentTitle(context.getString(R.string.session_channel_name))
        .build()

    fun ongoing(model: SessionNotificationModel): Notification {
        val builder =
            baseBuilder()
                .setContentTitle(model.sequenceName.ifBlank { context.getString(R.string.session_untitled) })
                .setContentText(contentText(model))
                .setOngoing(true)
        val chronometer = model.chronometer
        if (chronometer != null) {
            builder
                .setUsesChronometer(true)
                .setChronometerCountDown(chronometer.countDown)
                .setWhen(chronometer.whenWall)
                .setShowWhen(true)
        } else {
            builder.setUsesChronometer(false).setShowWhen(false)
        }
        if (model.isPaused) {
            builder.addAction(0, context.getString(R.string.session_action_resume), serviceAction(SessionService.ACTION_RESUME))
        } else {
            builder.addAction(0, context.getString(R.string.session_action_pause), serviceAction(SessionService.ACTION_PAUSE))
        }
        builder.addAction(0, context.getString(R.string.session_action_end), serviceAction(SessionService.ACTION_END))
        return builder.build()
    }

    /**
     * Posts the "sit complete" summary after the ongoing notification is removed. A sit ended by hand
     * gets none: it was ended at the screen, which already says so.
     */
    fun postCompletion(model: SessionNotificationModel) {
        if (model.outcome == SessionOutcome.ENDED_EARLY) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val title =
            context.getString(
                if (model.outcome == SessionOutcome.COMPLETED) R.string.session_complete_title else R.string.session_ended_title,
            )
        val notification =
            baseBuilder()
                .setContentTitle(title)
                .setContentText(
                    context.getString(
                        R.string.session_complete_text,
                        model.sequenceName.ifBlank { context.getString(R.string.session_untitled) },
                        DurationFormatter.formatCountUp(loggedSeconds(model.meditatedMs) * 1_000L),
                    ),
                )
                .setAutoCancel(true)
                .setShowWhen(true)
                .build()
        manager.notify(COMPLETION_ID, notification)
    }

    fun update(notification: Notification) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        manager.notify(ONGOING_ID, notification)
    }

    private fun contentText(model: SessionNotificationModel): String {
        val stage =
            if (model.arriving) {
                context.getString(R.string.session_arrival)
            } else if (model.stageIndex < 0) {
                context.getString(R.string.session_preparing)
            } else {
                context.getString(
                    R.string.session_stage_of,
                    model.stageName.ifBlank { context.getString(R.string.editor_stage_placeholder, model.stageIndex + 1) },
                    model.stageIndex + 1,
                    model.stageCount,
                )
            }
        val detail =
            when {
                model.phase == SessionPhase.COUNT && model.isPaused ->
                    context.resources.getQuantityString(R.plurals.session_paused_count, model.targetCount, model.currentCount, model.targetCount)

                model.phase == SessionPhase.COUNT -> context.resources.getQuantityString(R.plurals.session_count_progress, model.targetCount, model.currentCount, model.targetCount)

                model.isPaused && model.pausedRemainingMs != null ->
                    context.getString(R.string.session_paused_left, DurationFormatter.formatCountdown(model.pausedRemainingMs))

                model.isPaused -> context.getString(R.string.session_paused)

                model.phase == SessionPhase.OPEN_PAST_HORIZON -> context.getString(R.string.session_open_past_horizon)

                else -> null
            }
        return if (detail == null) stage else "$stage · $detail"
    }

    private fun baseBuilder(): NotificationCompat.Builder = NotificationCompat
        .Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setContentIntent(launchAppPendingIntent(context))

    private fun serviceAction(action: String): PendingIntent = PendingIntent.getService(
        context,
        action.hashCode(),
        Intent(context, SessionService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL_ID = "session_active"
        const val ONGOING_ID = 0x5E55
        const val COMPLETION_ID = 0x5E56
    }
}
