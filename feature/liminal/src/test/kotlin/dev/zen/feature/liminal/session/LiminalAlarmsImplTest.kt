package dev.zen.feature.liminal.session

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.scheduling.AlarmClockSchedulerImpl
import dev.zen.core.scheduling.AlarmScheduler
import dev.zen.core.scheduling.ExactAlarmRequest
import dev.zen.core.scheduling.WakeLockScheduler
import dev.zen.core.testing.FakeClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class LiminalAlarmsImplTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val shadowAlarmManager = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val clock = FakeClock(initialElapsedRealtimeMs = 100_000L, initialWallTimeMillis = 1_700_000_000_000L)
    private val scheduler = AlarmClockSchedulerImpl(context, clock, WakeLockScheduler(context, clock, TestScope(UnconfinedTestDispatcher())))
    private val alarms = LiminalAlarmsImpl(context, scheduler)

    @Before
    fun allowExactAlarms() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @Test
    fun schedule_armsAnAlarmClockForTheLiminalReceiverWithIdempotencyExtras() {
        alarms.schedule("night-1", sequenceNumber = 4, triggerAtElapsed = 160_000L)

        val alarm = requireNotNull(shadowAlarmManager.nextScheduledAlarm)
        assertThat(alarm.alarmClockInfo?.triggerTime).isEqualTo(1_700_000_000_000L + 60_000L)
        val fired = shadowOf(alarm.operation).savedIntent
        assertThat(fired.component).isEqualTo(ComponentName(context, LiminalAlarmReceiver::class.java))
        assertThat(fired.action).isEqualTo(LiminalAlarmReceiver.ACTION_CUE)
        assertThat(fired.getStringExtra(AlarmScheduler.EXTRA_TOKEN)).isEqualTo("night-1")
        assertThat(fired.getIntExtra(AlarmScheduler.EXTRA_SEQUENCE_NUMBER, -1)).isEqualTo(4)
        assertThat(shadowOf(alarm.alarmClockInfo?.showIntent).savedIntent.getBooleanExtra(EXTRA_OPEN_NIGHT, false)).isTrue()
    }

    @Test
    fun theNightAlarmLivesBesideASitAlarm_andCancelRemovesOnlyIt() {
        scheduler.schedule(
            ExactAlarmRequest(
                namespace = "sequences",
                token = "sit",
                sequenceNumber = 0,
                triggerAtElapsed = 130_000L,
                operationIntent = Intent().setComponent(ComponentName(context, "dev.zen.test.SitReceiver")),
                showActivityIntent = PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE),
            ),
        )
        alarms.schedule("night-1", sequenceNumber = 0, triggerAtElapsed = 160_000L)
        assertThat(shadowAlarmManager.scheduledAlarms).hasSize(2)

        alarms.cancel()

        val remaining = shadowAlarmManager.scheduledAlarms.single()
        assertThat(shadowOf(remaining.operation).savedIntent.component?.className).isEqualTo("dev.zen.test.SitReceiver")
    }
}
