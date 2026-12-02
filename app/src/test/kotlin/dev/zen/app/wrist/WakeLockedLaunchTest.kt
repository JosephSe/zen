package dev.zen.app.wrist

import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WakeLockedLaunchTest {
    private val power = ApplicationProvider.getApplicationContext<android.app.Application>().getSystemService(PowerManager::class.java)
    private val dispatcher = StandardTestDispatcher()
    private val failures = mutableListOf<Throwable>()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, e -> failures += e })

    private fun held(): Boolean = ShadowPowerManager.getLatestWakeLock()?.isHeld == true

    @Test
    fun theLockIsHeldWhileTheWorkRuns_andLetGoWhenItEnds() {
        val gate = CompletableDeferred<Unit>()
        scope.launchHoldingWakeLock(power, "zen:test", timeoutMs = 10_000L) { gate.await() }
        dispatcher.scheduler.runCurrent()
        assertThat(held()).isTrue()

        gate.complete(Unit)
        dispatcher.scheduler.runCurrent()

        assertThat(held()).isFalse()
    }

    // #65: a wrist message whose handling hangs never keeps the phone awake past the ceiling.
    @Test
    fun aHungJob_holdsTheLockNoLongerThanTheCeiling() {
        val job = scope.launchHoldingWakeLock(power, "zen:test", timeoutMs = 15_000L) { CompletableDeferred<Unit>().await() }
        dispatcher.scheduler.runCurrent()
        assertThat(held()).isTrue()

        ShadowSystemClock.advanceBy(Duration.ofMillis(14_999L))
        assertThat(held()).isTrue()
        // Robolectric lets a timed lock go once its deadline has passed.
        ShadowSystemClock.advanceBy(Duration.ofMillis(2L))

        assertThat(held()).isFalse()
        assertThat(job.isActive).isTrue()
        job.cancel()
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun theLockIsLetGo_whenTheWorkThrows() {
        scope.launchHoldingWakeLock(power, "zen:test", timeoutMs = 10_000L) { error("boom") }
        dispatcher.scheduler.runCurrent()

        assertThat(failures.single()).hasMessageThat().isEqualTo("boom")
        assertThat(held()).isFalse()
    }

    @Test
    fun theLockIsLetGo_whenTheScopeIsCancelledBeforeTheWorkStarts() {
        scope.launchHoldingWakeLock(power, "zen:test", timeoutMs = 10_000L) { CompletableDeferred<Unit>().await() }
        scope.cancel()
        dispatcher.scheduler.runCurrent()

        assertThat(held()).isFalse()
    }

    @Test
    fun withoutAPowerService_theWorkStillRuns() {
        var ran = false

        scope.launchHoldingWakeLock(null, "zen:test", timeoutMs = 10_000L) { ran = true }
        dispatcher.scheduler.runCurrent()

        assertThat(ran).isTrue()
    }
}
