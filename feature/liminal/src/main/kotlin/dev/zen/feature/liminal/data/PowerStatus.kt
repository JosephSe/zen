package dev.zen.feature.liminal.data

import android.content.Context
import android.os.BatteryManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

data class PowerState(
    val isCharging: Boolean,
    /** `0..100`, or `-1` when unknown. */
    val batteryPct: Int,
)

/** Reads charging state for the mattress-placement safety warning (plan 0002 §1.2). */
fun interface PowerStatus {
    fun current(): PowerState
}

class AndroidPowerStatus
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : PowerStatus {
    override fun current(): PowerState {
        val battery = context.getSystemService(BatteryManager::class.java) ?: return PowerState(isCharging = false, batteryPct = -1)
        return PowerState(
            isCharging = battery.isCharging,
            batteryPct = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 } ?: -1,
        )
    }
}
