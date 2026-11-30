package dev.zen.feature.sequences.session

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.zen.core.scheduling.AlarmScheduler
import dev.zen.core.scheduling.ExactAlarmRequest
import javax.inject.Inject
import javax.inject.Singleton

/** Arms the single "sequences" exact alarm. A seam so the controller stays a pure JVM unit. */
interface SessionAlarms {
    fun schedule(token: String, sequenceNumber: Int, triggerAtElapsed: Long)

    fun cancel()
}

/** Starts or attaches [SessionService]. May throw `ForegroundServiceStartNotAllowedException` from the background. */
fun interface SessionServiceLauncher {
    fun start()
}

/** `Settings.Global.BOOT_COUNT`: elapsedRealtime values from a previous boot are meaningless. */
fun interface BootCountProvider {
    fun bootCount(): Int
}

@Singleton
class SessionAlarmsImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val scheduler: AlarmScheduler,
) : SessionAlarms {
    override fun schedule(token: String, sequenceNumber: Int, triggerAtElapsed: Long) {
        scheduler.schedule(
            ExactAlarmRequest(
                namespace = NAMESPACE,
                token = token,
                sequenceNumber = sequenceNumber,
                triggerAtElapsed = triggerAtElapsed,
                operationIntent = Intent(context, BellAlarmReceiver::class.java).setAction(BellAlarmReceiver.ACTION_BELL),
                showActivityIntent = launchAppPendingIntent(context),
            ),
        )
    }

    override fun cancel() = scheduler.cancel(NAMESPACE)

    companion object {
        const val NAMESPACE = "sequences"
    }
}

class SessionServiceLauncherImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : SessionServiceLauncher {
    override fun start() {
        context.startForegroundService(Intent(context, SessionService::class.java))
    }
}

class SystemBootCountProvider
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : BootCountProvider {
    override fun bootCount(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
}

/** Intent extra that asks the launcher activity to open the session screen (notification deep link). */
const val EXTRA_OPEN_SESSION = "dev.zen.extra.OPEN_SESSION"

/** Opens the app's launcher activity on the session screen (the feature module does not know `MainActivity`). */
internal fun launchAppPendingIntent(context: Context): PendingIntent {
    val launch =
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName)
    launch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    launch.putExtra(EXTRA_OPEN_SESSION, true)
    return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
