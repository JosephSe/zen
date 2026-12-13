package dev.zen.wear

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.ongoing.OngoingActivity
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
import java.time.Duration

/** Android refusing the `health` foreground type, as it does without the heart-rate permission. */
@Implements(Service::class)
class RefusingHealthShadowService : ShadowService() {
    @Implementation
    public override fun startForeground(id: Int, notification: Notification, foregroundServiceType: Int) {
        if (foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH != 0) throw SecurityException("health refused")
        super.startForeground(id, notification, foregroundServiceType)
    }
}

/** Android 12+ throwing ForegroundServiceStartNotAllowedException (IllegalStateException) on background FGS start. */
@Implements(Service::class)
class RefusingBackgroundStartShadowService : ShadowService() {
    @Implementation
    public override fun startForeground(id: Int, notification: Notification, foregroundServiceType: Int): Unit = throw IllegalStateException("background foreground-service start refused")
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

    // The watch process can be reclaimed during the 5-hour silence gate; arming must outlive it.

    private val arming get() = WristArming(app)

    @Test
    fun arming_isKeptOnDisk_withADeadline_untilDisarmed() {
        allowHeartRate()

        val service = start(WristNightService.ACTION_ARM)

        assertThat(arming.remainingMs()).isAtLeast(WristNightService.ARMED_MAX_MS - 60_000L)
        service.onStartCommand(Intent(app, WristNightService::class.java).setAction(WristNightService.ACTION_DISARM), 0, 2)
        assertThat(arming.remainingMs()).isEqualTo(0L)
        service.onDestroy()
    }

    @Test
    fun anArmedService_asksAndroidToBringItBack_butAnUnarmedOneDoesNot() {
        allowHeartRate()
        val armed = Robolectric.buildService(WristNightService::class.java).create().get()
        val whileArmed = armed.onStartCommand(Intent(app, WristNightService::class.java).setAction(WristNightService.ACTION_ARM), 0, 1)
        armed.onDestroy()
        arming.clear()
        val idle = Robolectric.buildService(WristNightService::class.java).create().get()
        val whileIdle = idle.onStartCommand(Intent(app, WristNightService::class.java).setAction(WristNightService.ACTION_STOP_SAMPLING), 0, 1)
        idle.onDestroy()

        assertThat(whileArmed).isEqualTo(Service.START_STICKY)
        assertThat(whileIdle).isEqualTo(Service.START_NOT_STICKY)
    }

    @Test
    fun aSystemRestart_rearmsFromTheDeadlineOnDisk() {
        allowHeartRate()
        arming.armFor(3 * 60 * 60_000L)
        val service = Robolectric.buildService(WristNightService::class.java).create().get()

        val result = service.onStartCommand(null, 0, 1)

        assertThat(result).isEqualTo(Service.START_STICKY)
        assertThat(WristRuntime.armed.value).isTrue()
        assertThat(shadowOf(service).lastForegroundNotification).isNotNull()
        assertThat(shadowOf(service).isStoppedBySelf).isFalse()
        service.onDestroy()
    }

    @Test
    fun aSystemRestart_afterTheDeadline_stopsInsteadOfRearming() {
        allowHeartRate()
        arming.armFor(-1L)
        val service = Robolectric.buildService(WristNightService::class.java).create().get()

        val result = service.onStartCommand(null, 0, 1)

        assertThat(result).isEqualTo(Service.START_NOT_STICKY)
        assertThat(WristRuntime.armed.value).isFalse()
        assertThat(shadowOf(service).isStoppedBySelf).isTrue()
        assertThat(shadowOf(service).lastForegroundNotification).isNull()
        assertThat(arming.remainingMs()).isEqualTo(0L)
    }

    @Test
    @Config(shadows = [RefusingBackgroundStartShadowService::class])
    fun aSystemRestart_whenForegroundStartIsRefused_stopsSafelyAndKeepsTheDiskDeadline() {
        allowHeartRate()
        arming.armFor(3 * 60 * 60_000L)
        val service = Robolectric.buildService(WristNightService::class.java).create().get()

        val result = service.onStartCommand(null, 0, 1)

        assertThat(result).isEqualTo(Service.START_NOT_STICKY)
        assertThat(shadowOf(service).isStoppedBySelf).isTrue()
        assertThat(WristRuntime.armed.value).isFalse()
        assertThat(arming.remainingMs()).isGreaterThan(0L)
    }

    @Test
    @Config(shadows = [RefusingHealthShadowService::class])
    fun disarm_withRevokedHealthPermission_stillClearsTheDiskDeadline() {
        arming.armFor(3 * 60 * 60_000L)

        val service = start(WristNightService.ACTION_DISARM)

        assertThat(arming.remainingMs()).isEqualTo(0L)
        assertThat(shadowOf(service).isStoppedBySelf).isTrue()
        assertThat(WristRuntime.armed.value).isFalse()
    }

    @Test
    fun disarm_whileSampling_stopsImmediately() {
        allowHeartRate()
        shadowOf(app.getSystemService(BatteryManager::class.java)).setIsCharging(false)
        val service = start(WristNightService.ACTION_ARM)
        service.onStartCommand(Intent(app, WristNightService::class.java).setAction(WristNightService.ACTION_SAMPLE), 0, 2)

        service.onStartCommand(Intent(app, WristNightService::class.java).setAction(WristNightService.ACTION_DISARM), 0, 3)

        assertThat(shadowOf(service).isStoppedBySelf).isTrue()
        assertThat(WristRuntime.armed.value).isFalse()
        assertThat(arming.remainingMs()).isEqualTo(0L)
        service.onDestroy()
    }

    // delay(12 h) counts uptime, which stops while the watch sleeps: it stayed armed well past 12 hours.
    @Test
    fun theTwelveHourDisarm_followsTheWallClock_notTheTimeTheWatchWasAwake() {
        allowHeartRate()
        val service = start(WristNightService.ACTION_ARM)
        assertThat(WristRuntime.armed.value).isTrue()

        // Twelve hours pass, nearly all of them asleep: the wall clock moves, uptime hardly does.
        arming.armFor(-1L)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))

        assertThat(WristRuntime.armed.value).isFalse()
        assertThat(shadowOf(service).isStoppedBySelf).isTrue()
    }

    @Test
    fun aRestoredService_disarmsWhenTheOriginalDeadlineComes_notTwelveHoursLater() {
        allowHeartRate()
        arming.armFor(60_000L)
        val service = Robolectric.buildService(WristNightService::class.java).create().get()
        service.onStartCommand(null, 0, 1)
        assertThat(WristRuntime.armed.value).isTrue()

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))

        assertThat(WristRuntime.armed.value).isFalse()
        assertThat(shadowOf(service).isStoppedBySelf).isTrue()
        assertThat(arming.remainingMs()).isEqualTo(0L)
    }

    @Test
    fun aPhoneRequest_toAReclaimedWatch_rearmsFromTheDeadlineOnDisk() {
        allowHeartRate()
        shadowOf(app.getSystemService(BatteryManager::class.java)).setIsCharging(true)
        arming.armFor(3 * 60 * 60_000L)

        val service = start(WristNightService.ACTION_SAMPLE)

        assertThat(WristRuntime.armed.value).isTrue()
        assertThat(shadowOf(service).isStoppedBySelf).isFalse()
        service.onDestroy()
    }

    @Test
    fun aPhoneRequest_toAnUnarmedWatch_keepsTheServiceUntilSamplingEnds() {
        shadowOf(app.getSystemService(BatteryManager::class.java)).setIsCharging(false)

        val service = start(WristNightService.ACTION_SAMPLE)

        assertThat(shadowOf(service).isStoppedBySelf).isFalse()
        assertThat(WristRuntime.armed.value).isFalse()
        service.onDestroy()
    }

    @Test
    fun openingTheWatchApp_bringsBackAnArmedService_thatAndroidReclaimed() {
        allowHeartRate()
        WristNightService.restoreIfArmed(app)
        assertThat(shadowOf(app).nextStartedService).isNull()

        arming.armFor(3 * 60 * 60_000L)
        WristNightService.restoreIfArmed(app)

        assertThat(shadowOf(app).nextStartedService?.action).isEqualTo(WristNightService.ACTION_RESTORE)
    }

    // Without a way back to the screen, the watch drops to the watch face long before 4 AM.

    @Test
    fun theArmedNotification_isAnOngoingActivity_thatOpensTheWatchApp() {
        allowHeartRate()
        val service = start(WristNightService.ACTION_ARM)

        val notification = shadowOf(service).lastForegroundNotification
        app.getSystemService(NotificationManager::class.java).notify(WristNightService.NOTIFICATION_ID, notification)
        val ongoing = OngoingActivity.recoverOngoingActivity(app)

        assertThat(ongoing).isNotNull()
        assertThat(shadowOf(ongoing?.touchIntent).savedIntent.component?.className).isEqualTo(WristActivity::class.java.name)
        service.onDestroy()
    }

    @Test
    fun notificationPermission_isOnlyAskedForWhereAndroidAsks() {
        val requested = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertThat(requested.toList()).contains(Manifest.permission.POST_NOTIFICATIONS)

        assertThat(WristNightService.notificationsAllowed(app)).isFalse()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertThat(WristNightService.notificationsAllowed(app)).isTrue()
    }

    @Test
    fun manifest_declaresBackgroundHeartRatePermissions_andTracksPermissionState() {
        val requested = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertThat(requested.toList()).contains(WristNightService.backgroundHeartRatePermission)

        assertThat(WristNightService.backgroundHeartRateAllowed(app)).isFalse()
        shadowOf(app).grantPermissions(WristNightService.backgroundHeartRatePermission)
        assertThat(WristNightService.backgroundHeartRateAllowed(app)).isTrue()
    }

    @Test
    @Config(sdk = [35])
    fun manifest_declaresBodySensorsBackgroundOnApi35AndEarlier() {
        val requested = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertThat(requested.toList()).contains(Manifest.permission.BODY_SENSORS_BACKGROUND)
    }
}
