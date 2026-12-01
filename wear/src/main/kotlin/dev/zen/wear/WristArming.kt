package dev.zen.wear

import android.content.Context

/**
 * When the wrist gate is armed until, kept on disk: Wear OS may reclaim the watch process during the
 * night, and a RAM-only flag would then silently disarm it. Wall-clock time, so it survives a reboot.
 */
internal class WristArming(
    context: Context,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Arms for [durationMs] from now (an earlier deadline is replaced). */
    fun armFor(durationMs: Long) {
        prefs.edit().putLong(ARMED_UNTIL, now() + durationMs).apply()
    }

    /** What is left of the arming; 0 when not armed or past its deadline. */
    fun remainingMs(): Long = (prefs.getLong(ARMED_UNTIL, 0L) - now()).coerceAtLeast(0L)

    fun clear() {
        prefs.edit().remove(ARMED_UNTIL).apply()
    }

    private companion object {
        const val FILE = "zen_wrist_arming"
        const val ARMED_UNTIL = "armed_until_wall_ms"
    }
}
