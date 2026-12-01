package dev.zen.core.scheduling

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowPowerManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val FALLBACK_ACTION = "dev.zen.test.FALLBACK"

/** Android refusing an exact alarm even though the permission check passed. */
@Implements(AlarmManager::class)
class RefusingAlarmManagerShadow : ShadowAlarmManager() {
    @Implementation
    override fun setAlarmClock(info: AlarmManager.AlarmClockInfo, operation: PendingIntent) = throw SecurityException("no exact alarms")
}

/** Holds the arming thread inside `setAlarmClock` until the test lets it go. */
@Implements(AlarmManager::class)
class GatedAlarmManagerShadow : ShadowAlarmManager() {
    @Implementation
    override fun setAlarmClock(info: AlarmManager.AlarmClockInfo, operation: PendingIntent) {
        entered.countDown()
        proceed.await(5, TimeUnit.SECONDS)
        super.setAlarmClock(info, operation)
    }

    companion object {
        var entered = CountDownLatch(1)
        var proceed = CountDownLatch(1)

        fun reset() {
            entered = CountDownLatch(1)
            proceed = CountDownLatch(1)
        }
    }
}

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

    private fun request(
        seq: Int = 3,
        triggerAtElapsed: Long = 80_000L,
        namespace: String = "sequences",
        operation: Intent = receiverIntent,
    ) = ExactAlarmRequest(
        namespace = namespace,
        token = "token-1",
        sequenceNumber = seq,
        triggerAtElapsed = triggerAtElapsed,
        operationIntent = operation,
        showActivityIntent = showIntent,
    )

    /** What the system does when it delivers an alarm: it is no longer set. */
    private fun fireNextAlarm() {
        alarmManager.cancel(requireNotNull(shadowAlarmManager.nextScheduledAlarm?.operation))
        assertThat(shadowAlarmManager.scheduledAlarms).isEmpty()
    }

    @Test
    fun cancelAfterProcessDeath_matchesAnAlarmWithAnAction() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.schedule(request(operation = Intent(receiverIntent).setAction("dev.zen.test.BELL")))

        AlarmClockSchedulerImpl(context, clock, WakeLockScheduler(context, clock, testScope)).cancel("sequences")

        assertThat(shadowAlarmManager.scheduledAlarms).isEmpty()
    }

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
    fun cancelAfterProcessDeath_stillRemovesTheSystemAlarm() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.schedule(request())

        // A new process: nothing in memory, the system alarm still set.
        AlarmClockSchedulerImpl(context, clock, WakeLockScheduler(context, clock, testScope)).cancel("sequences")

        assertThat(shadowAlarmManager.scheduledAlarms).isEmpty()
    }

    @Test
    fun cancelAfterProcessDeath_leavesTheOtherNamespaceArmed() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.schedule(request())
        scheduler.schedule(request(namespace = "liminal"))

        AlarmClockSchedulerImpl(context, clock, WakeLockScheduler(context, clock, testScope)).cancel("sequences")

        assertThat(shadowAlarmManager.scheduledAlarms).hasSize(1)
    }

    @Test
    fun aDeliveredAlarm_isNotArmedAgainByAClockChange() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.schedule(request(seq = 3))
        fireNextAlarm()

        scheduler.markDelivered("sequences", "token-1", 3)
        scheduler.rescheduleAll()

        assertThat(shadowAlarmManager.scheduledAlarms).isEmpty()
    }

    @Test
    fun aLateDeliveryOfAReplacedAlarm_keepsTheNewerOne() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.schedule(request(seq = 4))

        scheduler.markDelivered("sequences", "token-1", 3)
        scheduler.markDelivered("sequences", "an-older-session", 4)
        fireNextAlarm()
        scheduler.rescheduleAll()

        assertThat(shadowAlarmManager.scheduledAlarms).hasSize(1)
    }

    @Test
    @Config(shadows = [RefusingAlarmManagerShadow::class])
    fun aRefusedExactAlarm_fallsBackToTheWakeLock_insteadOfCrashing() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)

        scheduler.schedule(request())

        assertThat(scheduler.usingFallback.value).isTrue()
        assertThat(ShadowPowerManager.getLatestWakeLock()?.isHeld).isTrue()
        scheduler.cancel("sequences")
        assertThat(ShadowPowerManager.getLatestWakeLock()?.isHeld).isFalse()
    }

    @Test
    @Config(shadows = [GatedAlarmManagerShadow::class])
    fun cancelWhileAnAlarmIsBeingArmed_leavesNothingBehind() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        GatedAlarmManagerShadow.reset()
        val arming = thread { scheduler.schedule(request()) }
        assertThat(GatedAlarmManagerShadow.entered.await(5, TimeUnit.SECONDS)).isTrue()

        val cancelling = thread { scheduler.cancel("sequences") }
        // Long enough for an unguarded cancel to run ahead of the alarm it should remove.
        cancelling.join(200)
        GatedAlarmManagerShadow.proceed.countDown()
        arming.join(5_000)
        cancelling.join(5_000)

        assertThat(shadowAlarmManager.scheduledAlarms).isEmpty()
    }

    @Test
    fun fallbackDelivery_holdsTheWakeLockUntilTheReceiverHasRun() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val heldDuringReceive = mutableListOf<Boolean>()
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    heldDuringReceive += ShadowPowerManager.getLatestWakeLock()?.isHeld == true
                }
            }
        context.registerReceiver(receiver, IntentFilter(FALLBACK_ACTION), Context.RECEIVER_NOT_EXPORTED)

        scheduler.schedule(request(triggerAtElapsed = clock.elapsedRealtime(), operation = Intent(FALLBACK_ACTION)))
        shadowOf(Looper.getMainLooper()).idle()

        assertThat(heldDuringReceive).containsExactly(true)
        assertThat(ShadowPowerManager.getLatestWakeLock()?.isHeld).isFalse()
        context.unregisterReceiver(receiver)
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
