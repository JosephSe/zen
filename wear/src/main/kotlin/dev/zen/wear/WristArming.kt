package dev.zen.wear

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * When the wrist gate is armed until, kept on disk: Wear OS may reclaim the watch process during the
 * night, and a RAM-only flag would then silently disarm it. Uses monotonic elapsed time within the
 * same boot (immune to NTP/DST wall-clock jumps) and a clamped wall-clock deadline across reboots.
 */
internal class WristArming(
    context: Context,
    private val nowWall: () -> Long = System::currentTimeMillis,
    private val nowElapsed: () -> Long = SystemClock::elapsedRealtime,
    private val bootCount: () -> Int = {
        Settings.Global.getInt(context.applicationContext.contentResolver, Settings.Global.BOOT_COUNT, 0)
    },
) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Arms for [durationMs] from now (an earlier deadline is replaced). */
    fun armFor(durationMs: Long) {
        val cap = durationMs.coerceAtLeast(0L)
        prefs
            .edit()
            .putLong(ARMED_UNTIL, nowWall() + durationMs)
            .putLong(ARMED_DURATION, cap)
            .putLong(ARMED_ELAPSED_UNTIL, nowElapsed() + durationMs)
            .putInt(ARMED_BOOT_COUNT, bootCount())
            .apply()
    }

    /** What is left of the arming; 0 when not armed or past its deadline, never longer than armed duration. */
    fun remainingMs(): Long {
        if (!prefs.contains(ARMED_UNTIL)) return 0L
        val cap = prefs.getLong(ARMED_DURATION, WristNightService.ARMED_MAX_MS).coerceAtLeast(0L)
        val sameBoot =
            prefs.contains(ARMED_ELAPSED_UNTIL) &&
                prefs.contains(ARMED_BOOT_COUNT) &&
                prefs.getInt(ARMED_BOOT_COUNT, -1) == bootCount()
        val raw =
            if (sameBoot) {
                prefs.getLong(ARMED_ELAPSED_UNTIL, 0L) - nowElapsed()
            } else {
                prefs.getLong(ARMED_UNTIL, 0L) - nowWall()
            }
        return raw.coerceIn(0L, cap)
    }

    fun clear() {
        prefs
            .edit()
            .remove(ARMED_UNTIL)
            .remove(ARMED_DURATION)
            .remove(ARMED_ELAPSED_UNTIL)
            .remove(ARMED_BOOT_COUNT)
            .apply()
    }

    private companion object {
        const val FILE = "zen_wrist_arming"
        const val ARMED_UNTIL = "armed_until_wall_ms"
        const val ARMED_DURATION = "armed_duration_ms"
        const val ARMED_ELAPSED_UNTIL = "armed_until_elapsed_ms"
        const val ARMED_BOOT_COUNT = "armed_boot_count"
    }
}
