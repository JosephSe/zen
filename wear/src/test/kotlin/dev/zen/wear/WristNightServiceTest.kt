package dev.zen.wear

import android.app.Application
import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristVerdict
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowService

/** Android refusing the `health` foreground type, as it does without the heart-rate permission. */
@Implements(Service::class)
class RefusingHealthShadowService : ShadowService() {
    @Implementation
    public override fun startForeground(id: Int, notification: Notification, foregroundServiceType: Int) {
        if (foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH != 0) throw SecurityException("health refused")
        super.startForeground(id, notification, foregroundServiceType)
    }
}

@RunWith(AndroidJUnit4::class)
class WristNightServiceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private class RecordingLink : WristLink {
        val sent = CompletableDeferred<Pair<String, ByteArray>>()

        override suspend fun reachable(): Boolean = true

        override suspend fun send(path: String, payload: ByteArray): Boolean {
            sent.complete(path to payload)
            return true
        }

        override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean = true
    }

    private fun start(action: String): WristNightService {
        val service = Robolectric.buildService(WristNightService::class.java).create().get()
        service.onStartCommand(Intent(app, WristNightService::class.java).setAction(action), 0, 1)
        return service
    }

    private fun allowHeartRate() = shadowOf(app).grantPermissions(WristNightService.heartRatePermission)

    // A service started with startForegroundService() that stops without startForeground() crashes the app.
    @Test
    @Config(shadows = [RefusingHealthShadowService::class])
    fun aRefusedHealthStart_stillGoesForeground_asAShortService_beforeStopping() {
        for (action in listOf(WristNightService.ACTION_SAMPLE, WristNightService.ACTION_ARM)) {
            val service = start(action)

            assertThat(shadowOf(service).lastForegroundNotification).isNotNull()
            assertThat(service.foregroundServiceType).isEqualTo(ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            assertThat(shadowOf(service).isStoppedBySelf).isTrue()
            assertThat(WristRuntime.armed.value).isFalse()
        }
    }

    @Test
    fun theManifest_declaresTheFallbackType() {
        val info = app.packageManager.getServiceInfo(android.content.ComponentName(app, WristNightService::class.java), 0)

        assertThat(info.foregroundServiceType)
            .isEqualTo(ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH or ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
    }

    @Test
    fun anAllowedStart_armsAsAHealthService() {
        allowHeartRate()

        val service = start(WristNightService.ACTION_ARM)

        assertThat(service.foregroundServiceType).isEqualTo(ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
        assertThat(shadowOf(service).isStoppedBySelf).isFalse()
        assertThat(WristRuntime.armed.value).isTrue()
        service.onDestroy()
    }

    @Test
    fun arming_withoutTheHeartRatePermission_doesNotStartTheService() {
        WristNightService.arm(app, on = true)

        assertThat(shadowOf(app).nextStartedService).isNull()
    }

    @Test
    fun aPhoneRequest_withoutTheHeartRatePermission_answersUnknown_withoutStartingTheService() = runBlocking {
        val link = RecordingLink()

        WristNightService.sample(app, link)

        assertThat(shadowOf(app).nextStartedService).isNull()
        val (path, payload) = withTimeout(5_000) { link.sent.await() }
        assertThat(path).isEqualTo(WristProtocol.VERDICT)
        assertThat(payload).isEqualTo(WristProtocol.encode(WristVerdict.UNKNOWN))
    }

    @Test
    fun withTheHeartRatePermission_requestsStartTheService() {
        allowHeartRate()

        WristNightService.arm(app, on = true)
        WristNightService.sample(app, RecordingLink())

        assertThat(shadowOf(app).nextStartedService?.action).isEqualTo(WristNightService.ACTION_ARM)
        assertThat(shadowOf(app).nextStartedService?.action).isEqualTo(WristNightService.ACTION_SAMPLE)
    }
}
