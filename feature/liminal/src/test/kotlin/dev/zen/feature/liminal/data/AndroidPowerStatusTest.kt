package dev.zen.feature.liminal.data

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidPowerStatusTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val battery = shadowOf(context.getSystemService(BatteryManager::class.java))

    @Test
    fun observe_followsThePlugWithoutWaitingForAResume() = runTest {
        battery.setIsCharging(false)
        battery.setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 70)
        val seen = mutableListOf<PowerState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { AndroidPowerStatus(context).observe().collect { seen += it } }
        assertThat(seen).containsExactly(PowerState(isCharging = false, batteryPct = 70))

        battery.setIsCharging(true)
        context.sendBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED))
        shadowOf(Looper.getMainLooper()).idle()
        runCurrent()

        assertThat(seen).containsExactly(PowerState(isCharging = false, batteryPct = 70), PowerState(isCharging = true, batteryPct = 70)).inOrder()
    }
}
