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
