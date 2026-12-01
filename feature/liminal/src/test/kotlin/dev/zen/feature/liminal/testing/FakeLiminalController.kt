package dev.zen.feature.liminal.testing

import dev.zen.core.testing.FakeClock
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightRuntime
import dev.zen.feature.liminal.domain.NightTapKind
import dev.zen.feature.liminal.session.ActiveNight
import dev.zen.feature.liminal.session.LiminalController
import dev.zen.feature.liminal.session.NightStartResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Drives the real pure timeline on a [FakeClock]; no alarms, audio or persistence. */
class FakeLiminalController(
    private val clock: FakeClock,
) : LiminalController {
    private val state = MutableStateFlow<ActiveNight?>(null)
    override val night: StateFlow<ActiveNight?> = state

    /** Simulates a daytime sit holding the practice lock. */
    var busy = false
    val started = mutableListOf<LiminalConfig>()
    var taps = 0
    var ends = 0
    var restores = 0

    override suspend fun start(config: LiminalConfig): NightStartResult {
        if (busy || state.value?.runtime?.isFinished == false) return NightStartResult.BUSY
        started += config
        state.value = ActiveNight(TOKEN, LiminalTimeline.start(config, clock.elapsedRealtime(), clock.currentTimeMillis()))
        return NightStartResult.STARTED
    }

    /** Whether each tap asked for the phone's own tick. */
    val tapsFeltOnPhone = mutableListOf<Boolean>()

    override suspend fun tap(feelOnPhone: Boolean): NightTapKind {
        taps++
        tapsFeltOnPhone += feelOnPhone
        val active = state.value ?: return NightTapKind.IGNORED
        val result = LiminalTimeline.tap(active.runtime, clock.elapsedRealtime())
        state.value = active.copy(runtime = result.runtime)
        return result.kind
    }

    private val recording = MutableStateFlow(false)
    override val recordingMemo: StateFlow<Boolean> = recording
    var memoStarts = 0
    var memoStops = 0

    /** What [startVoiceMemo] returns. */
    var memoAvailable = true

    override suspend fun startVoiceMemo(): Boolean {
        memoStarts++
        if (!memoAvailable) return false
        recording.value = true
        return true
    }

    override suspend fun stopVoiceMemo() {
        memoStops++
        recording.value = false
    }

    override suspend fun end() {
        ends++
        val active = state.value ?: return
        state.value = active.copy(runtime = LiminalTimeline.end(active.runtime, clock.elapsedRealtime()))
    }

    override suspend fun onAlarm(token: String, sequenceNumber: Int) {
        val active = state.value ?: return
        state.value = active.copy(runtime = LiminalTimeline.advanceDue(active.runtime, clock.elapsedRealtime()).runtime)
    }

    /** A night saved on disk by a process that has since died; [restoreIfNeeded] brings it back. */
    var savedNight: LiminalConfig? = null

    override suspend fun restoreIfNeeded() {
        restores++
        val saved = savedNight ?: return
        if (state.value == null) start(saved)
    }

    override fun dismissFinished() {
        if (state.value?.runtime?.isFinished == true) state.value = null
    }

    fun set(runtime: NightRuntime?) {
        state.value = runtime?.let { ActiveNight(TOKEN, it) }
    }

    private companion object {
        const val TOKEN = "fake-night"
    }
}
