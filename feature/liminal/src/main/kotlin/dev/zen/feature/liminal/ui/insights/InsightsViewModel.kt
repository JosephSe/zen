package dev.zen.feature.liminal.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.datastore.SettingsRepository
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.data.PracticeLogRepository
import dev.zen.feature.liminal.data.SleepStageSource
import dev.zen.feature.liminal.domain.ComparisonQuestions
import dev.zen.feature.liminal.domain.ComparisonReport
import dev.zen.feature.liminal.domain.GateAdvice
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.PracticeCorrelationAnalyzer
import dev.zen.feature.liminal.domain.PracticeInsights
import dev.zen.feature.liminal.domain.RemHitRate
import dev.zen.feature.liminal.domain.RemNight
import dev.zen.feature.liminal.domain.RemWindowAdvisor
import dev.zen.feature.liminal.domain.SleepStageInterval
import dev.zen.feature.liminal.domain.SweetSpot
import dev.zen.feature.liminal.domain.SweetSpots
import dev.zen.feature.liminal.session.LiminalController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Wearable REM across the recent nights that Health Connect has stages for. */
data class RemOverview(
    val syncedNights: Int,
    val hitRate: RemHitRate,
    /** `null` below [RemWindowAdvisor.MIN_NIGHTS] nights with late REM. */
    val advice: GateAdvice?,
    /** Latest synced night's sleep stages for the Hypnogram Architecture card. */
    val latestSyncedStages: List<SleepStageInterval> = emptyList(),
    /** The night [latestSyncedStages] belongs to, so the chart never mixes two different nights. */
    val latestSyncedNight: NightRecord? = null,
    /** Health Connect origins present on the nights in this overview. Empty when none were labeled. */
    val sleepSources: List<String> = emptyList(),
)

data class InsightsUiState(
    val loading: Boolean = true,
    val practice: PracticeInsights? = null,
    val nights: Int = 0,
    val latestNight: NightRecord? = null,
    val latestSweetSpots: List<SweetSpot> = emptyList(),
    val health: HealthAccess = HealthAccess.UNAVAILABLE,
    /** The sleep read was just refused; Android will not ask again, so point to Health Connect. */
    val healthDenied: Boolean = false,
    /** `null` until read (or when Health Connect cannot be read). */
    val rem: RemOverview? = null,
    /** `0` = protocol default. */
    val tunedGateMinutes: Int = 0,
    /** Completed-recall fraction. Null until the log has been read. */
    val comparison: ComparisonReport? = null,
    /** An armed night keeps the silence gate it was given. */
    val nightArmed: Boolean = false,
) {
    val defaultGateMinutes: Int get() = LiminalConfig.DEFAULT_SILENCE_GATE.inWholeMinutes.toInt()

    val adviceGateMinutes: Int? get() = rem?.advice?.let { (it.silenceGateMs / 60_000L).toInt() }

    /** The advice is already in use. */
    val adviceApplied: Boolean get() = adviceGateMinutes != null && adviceGateMinutes == tunedGateMinutes
}

/**
 * Liminal Insights (plan 0003 §4): evening sadhana vs morning outcomes, and (opt-in) the wearable's
 * REM Hit Rate with a 1-tap silence gate tuned to the user's late-REM onset.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InsightsViewModel
@Inject
constructor(
    history: NightHistoryRepository,
    practiceLog: PracticeLogRepository,
    private val sleep: SleepStageSource,
    private val settings: SettingsRepository,
    private val controller: LiminalController,
) : ViewModel() {
    private val health = MutableStateFlow(sleep.access())
    private val healthDenied = MutableStateFlow(false)

    /** Bumped to read the stages again with the permission unchanged. */
    private val healthReads = MutableStateFlow(0)
    private val nights = history.observeNightsWithEvents()

    private val practice =
        combine(nights, practiceLog.observeSits()) { list, sits ->
            Triple(list, PracticeCorrelationAnalyzer.analyze(list, sits), ComparisonQuestions.recollections(list, sits))
        }

    private val armed = controller.night.map { active -> active?.runtime?.isFinished == false }

    /** Re-read whenever the nights or the permission change. `null` while reading. */
    private val rem =
        combine(nights, health, healthReads) { list, access, _ -> list to access }
            .mapLatest { (list, access) -> if (access == HealthAccess.GRANTED) overview(list.take(RECENT_NIGHTS)) else null }
            .onStart { emit(null) }

    private val healthState = combine(health, healthDenied, rem) { access, denied, overview -> Triple(access, denied, overview) }

    val uiState: StateFlow<InsightsUiState> =
        combine(practice, healthState, settings.settings.map { it.liminalSilenceGateMinutes }, armed) { (list, insights, comparison), (access, denied, overview), gate, nightArmed ->
            val latest = list.firstOrNull()
            InsightsUiState(
                loading = false,
                practice = insights,
                nights = list.size,
                latestNight = latest,
                latestSweetSpots = latest?.let { SweetSpots.find(it.events) }.orEmpty(),
                health = access,
                healthDenied = denied && access != HealthAccess.GRANTED,
                rem = overview,
                tunedGateMinutes = gate,
                comparison = comparison,
                nightArmed = nightArmed,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), InsightsUiState())

    /**
     * Re-checks the permission (call on resume: it can be changed in Health Connect). Still allowed,
     * the stages are read again, since Fitbit may have synced the night while Zen was away.
     */
    fun refreshHealth() {
        val access = sleep.access()
        if (access == HealthAccess.GRANTED && health.value == HealthAccess.GRANTED) healthReads.update { it + 1 } else health.value = access
    }

    fun onHealthPermissionResult(granted: Boolean) {
        health.value = sleep.access()
        healthDenied.value = !granted
    }

    /** 1-tap: Ghost Chimes start at the user's own late-REM onset from the next night on. */
    fun tuneGate() {
        if (uiState.value.nightArmed) return
        val minutes = uiState.value.adviceGateMinutes ?: return
        viewModelScope.launch { settings.update { it.copy(liminalSilenceGateMinutes = minutes) } }
    }

    fun resetGate() {
        viewModelScope.launch { settings.update { it.copy(liminalSilenceGateMinutes = 0) } }
    }

    private suspend fun overview(recent: List<NightRecord>): RemOverview {
        if (recent.isEmpty()) return RemOverview(0, RemHitRate.NONE, null)
        val windows = recent.map(RemWindowAdvisor::windowOf)
        val all = sleep.stages(windows.minOf { it.first }, windows.maxOf { it.second })
        val synced = recent.map { it to RemWindowAdvisor.stagesFor(it, all) }.filter { it.second.isNotEmpty() }
        return RemOverview(
            syncedNights = synced.size,
            hitRate = synced.fold(RemHitRate.NONE) { total, (night, stages) -> total + RemWindowAdvisor.hitRate(night, stages) },
            advice = RemWindowAdvisor.advise(synced.map { (night, stages) -> RemNight(night.lightsOutWall, stages) }),
            latestSyncedStages = synced.firstOrNull()?.second.orEmpty(),
            latestSyncedNight = synced.firstOrNull()?.first,
            sleepSources =
            synced
                .flatMap { (_, stages) -> stages.mapNotNull { it.originId?.takeIf(String::isNotBlank) } }
                .distinct(),
        )
    }

    companion object {
        /** Nights (newest first) whose wearable stages are read. */
        const val RECENT_NIGHTS = 30
    }
}
