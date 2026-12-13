package dev.zen.core.testing

import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.audio.AudioRouteMonitor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeAudioRouteMonitor(
    initial: AudioRouteInfo = AudioRouteInfo.PHONE_SPEAKER,
) : AudioRouteMonitor {
    private val state = MutableStateFlow(initial)

    fun setRoute(route: AudioRouteInfo) {
        state.value = route
    }

    override fun currentRoute(): AudioRouteInfo = state.value

    override fun observeRoute(): Flow<AudioRouteInfo> = state
}
