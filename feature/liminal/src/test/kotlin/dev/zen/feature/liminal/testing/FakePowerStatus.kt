package dev.zen.feature.liminal.testing

import dev.zen.feature.liminal.data.PowerState
import dev.zen.feature.liminal.data.PowerStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Setting [state] is plugging in, unplugging or the battery level moving. */
class FakePowerStatus(
    initial: PowerState = PowerState(isCharging = false, batteryPct = 80),
) : PowerStatus {
    val state = MutableStateFlow(initial)

    override fun current(): PowerState = state.value

    override fun observe(): Flow<PowerState> = state
}
