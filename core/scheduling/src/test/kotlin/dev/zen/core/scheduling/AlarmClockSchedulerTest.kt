package dev.zen.core.scheduling

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.testing.FakeClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AlarmClockSchedulerTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val shadowAlarmManager = shadowOf(alarmManager)
    private val clock = FakeClock(initialElapsedRealtimeMs = 50_000L, initialWallTimeMillis = 1_700_000_000_000L)
    private val testScope = TestScope(UnconfinedTestDispatcher())
    private val scheduler = AlarmClockSchedulerImpl(context, clock, WakeLockScheduler(context, clock, testScope))

    private val showIntent: PendingIntent = PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
    private val receiverIntent = Intent().setComponent(ComponentName(context, "dev.zen.test.Receiver"))

    private fun request(seq: Int = 3, triggerAtElapsed: Long = 80_000L) = ExactAlarmRequest(
        namespace = "sequences",
        token = "token-1",
        sequenceNumber = seq,
        triggerAtElapsed = triggerAtElapsed,
        operationIntent = receiverIntent,
        showActivityIntent = showIntent,
    )

    @Test
    fun schedule_usesSetAlarmClockAtConvertedWallTime_withIdempotencyExtras() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.schedule(request())

        val alarm = shadowAlarmManager.nextScheduledAlarm
        assertThat(alarm).isNotNull()
        val scheduled = requireNotNull(alarm)
        assertThat(scheduled.alarmClockInfo?.triggerTime).isEqualTo(1_700_000_000_000L + 30_000L)
        assertThat(scheduled.alarmClockInfo?.showIntent).isEqualTo(showIntent)
        val fired = shadowOf(scheduled.operation).savedIntent
        assertThat(fired.component).isEqualTo(receiverIntent.component)
        assertThat(fired.getStringExtra(AlarmScheduler.EXTRA_TOKEN)).isEqualTo("token-1")
        assertThat(fired.getIntExtra(AlarmScheduler.EXTRA_SEQUENCE_NUMBER, -1)).isEqualTo(3)
        assertThat(scheduler.usingFallback.value).isFalse()
    }

    @Test
    fun scheduleAgain_replacesThePendingAlarmInTheNamespace() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.schedule(request(seq = 3))
        scheduler.schedule(request(seq = 4, triggerAtElapsed = 90_000L))

        assertThat(shadowAlarmManager.scheduledAlarms).hasSize(1)
        val scheduled = requireNotNull(shadowAlarmManager.nextScheduledAlarm)
        assertThat(shadowOf(scheduled.operation).savedIntent.getIntExtra(AlarmScheduler.EXTRA_SEQUENCE_NUMBER, -1)).isEqualTo(4)
    }

    @Test
    fun cancel_removesThePendingAlarm() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.schedule(request())
        scheduler.cancel("sequences")
        assertThat(shadowAlarmManager.scheduledAlarms).isEmpty()
    }

    @Test
    fun rescheduleAll_reconvertsAfterWallClockShift() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.schedule(request())
        clock.shiftWallClockOnly(3_600_000L)

        scheduler.rescheduleAll()

        assertThat(shadowAlarmManager.scheduledAlarms).hasSize(1)
        val scheduled = requireNotNull(shadowAlarmManager.nextScheduledAlarm)
        assertThat(scheduled.alarmClockInfo?.triggerTime).isEqualTo(1_700_000_000_000L + 3_600_000L + 30_000L)
    }

    @Test
    fun exactAlarmsDenied_fallsBackToWakeLockScheduler() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        scheduler.schedule(request())
        assertThat(shadowAlarmManager.scheduledAlarms).isEmpty()
        assertThat(scheduler.usingFallback.value).isTrue()
        scheduler.cancel("sequences")
    }
}
