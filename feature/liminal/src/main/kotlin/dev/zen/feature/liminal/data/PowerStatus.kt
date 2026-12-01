package dev.zen.feature.liminal.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

data class PowerState(
    val isCharging: Boolean,
    /** `0..100`, or `-1` when unknown. */
    val batteryPct: Int,
)

/** Reads charging state for the mattress-placement safety warning (plan 0002 §1.2). */
interface PowerStatus {
    fun current(): PowerState

    /** [current] now and after every change: plugging in, unplugging, the level moving. */
    fun observe(): Flow<PowerState>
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

    /** `ACTION_BATTERY_CHANGED` is sticky, so the first state arrives as soon as the receiver is in. */
    override fun observe(): Flow<PowerState> = callbackFlow {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    trySend(current())
                }
            }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        trySend(current())
        awaitClose { context.unregisterReceiver(receiver) }
    }.distinctUntilChanged()
}
