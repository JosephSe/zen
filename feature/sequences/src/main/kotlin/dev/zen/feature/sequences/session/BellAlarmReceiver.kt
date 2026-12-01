package dev.zen.feature.sequences.session

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.zen.core.common.ApplicationScope
import dev.zen.core.scheduling.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Exact-alarm delivery (plan §6.2.1, < 200 ms). The controller only steps the timeline, re-arms
 * and persists under its mutex; the bell is launched asynchronously and never awaited here, so
 * `finish()` follows within milliseconds even for a 20 s `gong_temple × 3`.
 */
@AndroidEntryPoint
class BellAlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: SessionController

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    @Inject lateinit var scheduler: AlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_BELL) return
        val token = intent.getStringExtra(AlarmScheduler.EXTRA_TOKEN) ?: return
        val sequenceNumber = intent.getIntExtra(AlarmScheduler.EXTRA_SEQUENCE_NUMBER, -1)
        scheduler.markDelivered(SessionAlarmsImpl.NAMESPACE, token, sequenceNumber)
        val pending = goAsync()
        appScope.launch {
            try {
                controller.onAlarm(token, sequenceNumber)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_BELL = "dev.zen.session.action.BELL"
    }
}
