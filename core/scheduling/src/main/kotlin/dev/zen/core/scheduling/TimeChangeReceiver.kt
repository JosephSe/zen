package dev.zen.core.scheduling

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Emits whenever the wall clock or timezone shifts, so chronometer `when` values can be rebuilt. */
@Singleton
class WallClockEvents
@Inject
constructor() {
    private val _shifts = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val shifts: SharedFlow<Unit> = _shifts.asSharedFlow()

    fun notifyShift() {
        _shifts.tryEmit(Unit)
    }
}

/**
 * `ACTION_TIME_CHANGED` / `ACTION_TIMEZONE_CHANGED` (plan §6.1): re-converts every pending
 * monotonic alarm to wall time and tells notifications to re-anchor. Does no I/O (< 1 ms).
 */
@AndroidEntryPoint
class TimeChangeReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: AlarmScheduler

    @Inject lateinit var wallClockEvents: WallClockEvents

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIME_CHANGED && intent.action != Intent.ACTION_TIMEZONE_CHANGED) return
        scheduler.rescheduleAll()
        wallClockEvents.notifyShift()
    }
}
