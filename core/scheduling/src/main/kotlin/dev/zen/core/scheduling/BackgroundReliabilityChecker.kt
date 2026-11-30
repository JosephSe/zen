package dev.zen.core.scheduling

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class BackgroundReliability(
    val exactAlarmsAllowed: Boolean,
    val ignoringBatteryOptimizations: Boolean,
    val notificationsEnabled: Boolean,
) {
    val allGood: Boolean get() = exactAlarmsAllowed && ignoringBatteryOptimizations && notificationsEnabled
}

enum class ReliabilityFix {
    EXACT_ALARMS,
    BATTERY_OPTIMIZATION,
    NOTIFICATIONS,
}

/** Reads the device settings that make screen-off bells reliable, with deep links to fix each one. */
interface BackgroundReliabilityChecker {
    fun check(): BackgroundReliability

    fun fixIntent(fix: ReliabilityFix): Intent
}

@Singleton
class AndroidBackgroundReliabilityChecker
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : BackgroundReliabilityChecker {
    override fun check(): BackgroundReliability = BackgroundReliability(
        exactAlarmsAllowed = context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
        ignoringBatteryOptimizations = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled(),
    )

    // Sideloaded personal timer: asking for a Doze exemption is the point (plan §6.3).
    @SuppressLint("BatteryLife")
    override fun fixIntent(fix: ReliabilityFix): Intent = when (fix) {
        ReliabilityFix.EXACT_ALARMS -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri())

        ReliabilityFix.BATTERY_OPTIMIZATION -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri())

        ReliabilityFix.NOTIFICATIONS ->
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

    private fun packageUri(): Uri = Uri.fromParts("package", context.packageName, null)
}
