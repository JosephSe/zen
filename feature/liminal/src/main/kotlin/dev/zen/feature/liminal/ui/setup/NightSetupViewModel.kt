package dev.zen.feature.liminal.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.Clock
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.data.PowerState
import dev.zen.feature.liminal.data.PowerStatus
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.session.LiminalController
import dev.zen.feature.liminal.session.NightStartResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NightChoices(
    val mode: LiminalMode = LiminalMode.PASSIVE_TLR,
    val placement: PlacementMode = PlacementMode.MATTRESS_PILLOW,
    val profileId: Long? = null,
    val conditioning: Boolean = true,
)

/** Wall-clock preview of tonight's plan if started now. */
data class NightPlanPreview(
    val lightsOutWall: Long,
    /** First pulse of each Ghost Chime window (`PASSIVE_TLR`), or the wake bowl (`WBTB_CANWILD`). */
    val cueWalls: List<Long>,
)

data class NightSetupUiState(
    val loading: Boolean = true,
    val profiles: List<AcousticProfile> = emptyList(),
    val choices: NightChoices = NightChoices(),
    val power: PowerState = PowerState(isCharging = false, batteryPct = -1),
    val preview: NightPlanPreview? = null,
    /** A daytime sit is running, so the night could not start. */
    val busy: Boolean = false,
    val starting: Boolean = false,
) {
    val profile: AcousticProfile? get() = profiles.firstOrNull { it.id == choices.profileId } ?: profiles.firstOrNull()

    /** Plan 0002 §1.2: a charging phone does not belong on bedding. */
    val chargingOnBedding: Boolean get() = choices.placement == PlacementMode.MATTRESS_PILLOW && power.isCharging

    val lowBattery: Boolean get() = !power.isCharging && power.batteryPct in 0 until LOW_BATTERY_PCT

    val canStart: Boolean get() = !loading && profile != null && !starting

    companion object {
        const val LOW_BATTERY_PCT = 50
    }
}

/**
 * Liminal setup hub (plan 0002 §8 L3.1): protocol preset, placement with safety guidance, profile and
 * conditioning. Defaults to the choices of the most recent night.
 */
@HiltViewModel
class NightSetupViewModel
@Inject
constructor(
    profiles: AcousticProfileRepository,
    private val history: NightHistoryRepository,
    private val controller: LiminalController,
    private val powerStatus: PowerStatus,
    private val clock: Clock,
) : ViewModel() {
    private val choices = MutableStateFlow<NightChoices?>(null)
    private val power = MutableStateFlow(powerStatus.current())
    private val flags = MutableStateFlow(Flags())

    val uiState: StateFlow<NightSetupUiState> =
        combine(profiles.observeProfiles(), choices, power, flags) { list, chosen, powerState, flag ->
            if (chosen == null) {
                NightSetupUiState(power = powerState)
            } else {
                val state =
                    NightSetupUiState(
                        loading = false,
                        profiles = list,
                        choices = chosen,
                        power = powerState,
                        busy = flag.busy,
                        starting = flag.starting,
                    )
                state.copy(preview = state.profile?.let { preview(config(chosen, it)) })
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), NightSetupUiState())

    init {
        viewModelScope.launch {
            val list = profiles.observeProfiles().first()
            val last = history.observeNights().first().firstOrNull()
            choices.value =
                if (last == null) {
                    NightChoices(profileId = list.firstOrNull()?.id)
                } else {
                    NightChoices(
                        mode = last.mode,
                        placement = last.placementMode,
                        profileId = (list.firstOrNull { it.name == last.profileName } ?: list.firstOrNull())?.id,
                    )
                }
        }
    }

    fun onModeSelected(mode: LiminalMode) = edit { it.copy(mode = mode) }

    fun onPlacementSelected(placement: PlacementMode) = edit { it.copy(placement = placement) }

    fun onProfileSelected(id: Long) = edit { it.copy(profileId = id) }

    fun onConditioningChanged(enabled: Boolean) = edit { it.copy(conditioning = enabled) }

    /** Re-reads the charger state (call on resume). */
    fun refreshPower() {
        power.value = powerStatus.current()
    }

    /**
     * Starts tonight's night. [onStarted] opens the night screen; it also runs when this app's own
     * night is already running, so the user lands back on it.
     */
    fun start(onStarted: () -> Unit) {
        val state = uiState.value
        val profile = state.profile ?: return
        if (state.starting) return
        flags.value = Flags(starting = true)
        viewModelScope.launch {
            val result = controller.start(config(state.choices, profile))
            val ownNightRunning = controller.night.value?.runtime?.isFinished == false
            flags.value = Flags(busy = result == NightStartResult.BUSY && !ownNightRunning)
            if (result == NightStartResult.STARTED || ownNightRunning) onStarted()
        }
    }

    private fun edit(change: (NightChoices) -> NightChoices) {
        val current = choices.value ?: return
        choices.value = change(current)
        flags.value = flags.value.copy(busy = false)
    }

    private fun preview(config: LiminalConfig): NightPlanPreview {
        val runtime = LiminalTimeline.start(config, clock.elapsedRealtime(), clock.currentTimeMillis())
        val cues =
            runtime.pendingCues.filter { cue ->
                (cue.kind == CueKind.GHOST || cue.kind == CueKind.WAKE) && (cue.pulseIndex ?: 0) == 0
            }
        return NightPlanPreview(
            lightsOutWall = runtime.wallTimeOf(runtime.sleepStartElapsed),
            cueWalls = cues.map { runtime.wallTimeOf(it.atElapsed) },
        )
    }

    private data class Flags(
        val busy: Boolean = false,
        val starting: Boolean = false,
    )

    companion object {
        fun config(choices: NightChoices, profile: AcousticProfile) = LiminalConfig(
            mode = choices.mode,
            profile = profile,
            runBedtimeConditioning = choices.conditioning,
            placementMode = choices.placement,
        )
    }
}
