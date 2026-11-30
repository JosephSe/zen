package dev.zen.feature.liminal.session

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.scheduling.AlarmScheduler
import dev.zen.core.scheduling.ExactAlarmRequest
import javax.inject.Inject
import javax.inject.Singleton

/** Arms the single `"liminal"` exact alarm. A seam so the controller stays a JVM unit. */
interface LiminalAlarms {
    fun schedule(token: String, sequenceNumber: Int, triggerAtElapsed: Long)

    fun cancel()
}

/** Starts or attaches [LiminalService]. May throw `ForegroundServiceStartNotAllowedException` from the background. */
fun interface LiminalServiceLauncher {
    fun start()
}

@Singleton
class LiminalAlarmsImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val scheduler: AlarmScheduler,
) : LiminalAlarms {
    override fun schedule(token: String, sequenceNumber: Int, triggerAtElapsed: Long) {
        scheduler.schedule(
            ExactAlarmRequest(
                namespace = NAMESPACE,
                token = token,
                sequenceNumber = sequenceNumber,
                triggerAtElapsed = triggerAtElapsed,
                operationIntent = Intent(context, LiminalAlarmReceiver::class.java).setAction(LiminalAlarmReceiver.ACTION_CUE),
                showActivityIntent = launchNightPendingIntent(context),
            ),
        )
    }

    override fun cancel() = scheduler.cancel(NAMESPACE)

    companion object {
        const val NAMESPACE = "liminal"
    }
}

class LiminalServiceLauncherImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : LiminalServiceLauncher {
    override fun start() {
        context.startForegroundService(Intent(context, LiminalService::class.java))
    }
}

/** Intent extra asking the launcher activity to open the night screen (wired up in L3). */
const val EXTRA_OPEN_NIGHT = "dev.zen.extra.OPEN_NIGHT"

/** Opens the app's launcher activity (the feature module does not know `MainActivity`). */
internal fun launchNightPendingIntent(context: Context): PendingIntent {
    val launch =
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName)
    launch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    launch.putExtra(EXTRA_OPEN_NIGHT, true)
    return PendingIntent.getActivity(context, REQUEST_OPEN_NIGHT, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

private const val REQUEST_OPEN_NIGHT = 0x4E16
