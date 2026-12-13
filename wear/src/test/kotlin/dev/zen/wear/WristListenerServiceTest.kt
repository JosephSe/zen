package dev.zen.wear

import android.app.Application
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.wrist.SovereignWristLink
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import dev.zen.core.wrist.WristTransportPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class WristListenerServiceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private class RecordingLink : WristLink {
        val replied = CompletableDeferred<Triple<String, String, String>>()
        val sends = mutableListOf<String>()

        override suspend fun reachable(): Boolean = true

        override suspend fun send(path: String, payload: ByteArray): Boolean {
            sends += path
            return true
        }

        override suspend fun reply(nodeId: String, path: String, payload: ByteArray): Boolean {
            replied.complete(Triple(nodeId, path, payload.decodeToString()))
            return true
        }
    }

    private fun charging(on: Boolean) = shadowOf(app.getSystemService(BatteryManager::class.java)).setIsCharging(on)

    @Test
    fun aGhostTapOnTheCharger_isDeclinedToThePhone_insteadOfBuzzingThePuck() {
        charging(true)
        val link = RecordingLink()
        val played = mutableListOf<List<WristPulse>>()

        val declined = WristListenerService.handleGhostTap(app, fromNode = "phone-1", pulseIndex = 1, link = link) { played += it }

        assertThat(declined).isTrue()
        assertThat(played).isEmpty()
        val reply = runBlocking { withTimeout(5_000) { link.replied.await() } }
        assertThat(reply).isEqualTo(Triple("phone-1", WristProtocol.GHOST_TAP_DECLINED, "1"))
    }

    @Test
    fun aGhostTapOffTheCharger_buzzesTheWrist_andDeclinesNothing() {
        charging(false)
        val link = RecordingLink()
        val played = mutableListOf<List<WristPulse>>()

        val declined = WristListenerService.handleGhostTap(app, fromNode = "phone-1", pulseIndex = 2, link = link) { played += it }

        assertThat(declined).isFalse()
        assertThat(played.single()).isEqualTo(WristFeedback.ghostTap(2))
        assertThat(link.replied.isCompleted).isFalse()
        assertThat(link.sends).isEmpty()
    }

    @Test
    fun aBlockedSovereignLink_neitherBuzzesNorRepliesOnChargerOrOffCharger() {
        val raw = RecordingLink()
        val blocked = SovereignWristLink(raw, WristTransportPolicy.STRICT_OFFLINE_BLOCKED) { true }
        val played = mutableListOf<List<WristPulse>>()

        charging(false)
        assertThat(WristListenerService.handleGhostTap(app, fromNode = "phone-1", pulseIndex = 0, link = blocked) { played += it }).isTrue()
        charging(true)
        assertThat(WristListenerService.handleGhostTap(app, fromNode = "phone-1", pulseIndex = 1, link = blocked) { played += it }).isTrue()

        assertThat(played).isEmpty()
        assertThat(raw.replied.isCompleted).isFalse()
        assertThat(raw.sends).isEmpty()
    }
}
