package dev.zen.feature.liminal.session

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
 * Exact-alarm delivery for the night (plan 0002 §7, < 200 ms). The controller only steps the
 * timeline, re-arms and persists under its mutex; the Ghost Chime is launched and never awaited.
 */
@AndroidEntryPoint
class LiminalAlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: LiminalController

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    @Inject lateinit var scheduler: AlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CUE) return
        val token = intent.getStringExtra(AlarmScheduler.EXTRA_TOKEN) ?: return
        val sequenceNumber = intent.getIntExtra(AlarmScheduler.EXTRA_SEQUENCE_NUMBER, -1)
        scheduler.markDelivered(LiminalAlarmsImpl.NAMESPACE, token, sequenceNumber)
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
        const val ACTION_CUE = "dev.zen.liminal.action.CUE"
    }
}
