package dev.zen.feature.sequences.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.Clock
import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.dao.SessionLogDao
import dev.zen.core.datastore.SettingsRepository
import dev.zen.feature.sequences.data.SessionHistoryRepository
import dev.zen.feature.sequences.domain.ArrivalObservation
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SessionRecord
import dev.zen.feature.sequences.domain.toRecord
import dev.zen.feature.sequences.session.SessionController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class SessionSummaryUiState(
    val loading: Boolean = true,
    /** `null` once loaded means there is nothing to summarize (the screen just offers Done). */
    val record: SessionRecord? = null,
    /** Repeat starts at the depth of the sit just finished; `DAILY` after process death. */
    val depth: SadhanaDepth = SadhanaDepth.DAILY,
    val pitch: String? = null,
    val selected: Boolean = false,
    val note: String? = null,
    val before: ArrivalObservation? = null,
    val after: ArrivalObservation? = null,
    val arrivalError: Boolean = false,
)

/**
 * Summary of the sit that just ended. Reads the finished runtime the controller still holds; after
 * process death it falls back to the newest `session_log` row.
 */
@HiltViewModel
class SessionSummaryViewModel
@Inject
constructor(
    private val controller: SessionController,
    private val history: SessionHistoryRepository,
    private val clock: Clock,
    private val dao: LiminalDao? = null,
    private val settings: SettingsRepository? = null,
    private val haptics: HapticCuePlayer? = null,
    private val logs: SessionLogDao? = null,
    @param:ApplicationScope private val appScope: CoroutineScope? = null,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SessionSummaryUiState())
    val uiState: StateFlow<SessionSummaryUiState> = _uiState.asStateFlow()

    private val token = controller.session.value?.token
    private var offerId: String? = null
    private var dismissed = false

    init {
        val finished = controller.session.value?.runtime?.takeIf { it.isFinished }
        if (finished != null) {
            _uiState.value = SessionSummaryUiState(loading = false, record = finished.toRecord(clock.currentTimeMillis()), depth = finished.plan.depth, before = finished.arrival?.retained)
        } else {
            viewModelScope.launch {
                val record = history.latest()
                val saved = record?.let { logs?.arrivals(it.id) }.orEmpty()
                fun read(kind: String): ArrivalObservation? {
                    val item = saved.lastOrNull { it.kind == kind } ?: return null
                    return ArrivalObservation(item.cycleMs ?: return null, item.source, item.coveragePct, item.capturedWall)
                }
                _uiState.value = SessionSummaryUiState(loading = false, record = record, before = read("BEFORE"), after = read("AFTER"))
            }
        }
        if (dao != null && token != null && finished?.resonance != null) {
            viewModelScope.launch {
                dao.observeTones(clock.currentTimeMillis()).collect { tones ->
                    if (dismissed) return@collect
                    val offer = tones.find { it.link.id == token && it.outcome == "COMPLETED" && it.link.eligible(clock.currentTimeMillis()) }
                    offerId = offer?.link?.id
                    val pitch = offer?.link?.let { ResonanceCatalog.decode(it.descriptorJson) }?.let(ResonanceCatalog::pitch)
                    val selected = settings?.settings?.first()?.bridgeDraftId == token
                    if (!dismissed) _uiState.value = _uiState.value.copy(pitch = pitch, selected = selected, note = offer?.link?.note)
                }
            }
        }
    }

    fun checkIn(value: ArrivalObservation, keep: Boolean) {
        _uiState.value = _uiState.value.copy(after = value, arrivalError = false)
        if (!keep) return
        (appScope ?: viewModelScope).launch {
            val result = runCatching {
                val store = requireNotNull(logs)
                val id = token?.let { store.idByPracticeToken(it) } ?: _uiState.value.record?.id?.takeIf { it > 0 }
                store.keepArrival(value.aggregate(UUID.randomUUID().toString(), "AFTER", requireNotNull(id)))
            }
            if (result.isFailure) _uiState.value = _uiState.value.copy(arrivalError = true)
        }
    }

    fun choose(carry: Boolean, note: String?) {
        val id = offerId ?: return
        if (dismissed) return
        viewModelScope.launch {
            if (dao?.link(id)?.eligible(clock.currentTimeMillis()) != true) return@launch
            if (dao.noteTone(id, note) != 1) return@launch
            dismissed = !carry
            settings?.update { it.copy(bridgeDraftId = if (carry) id else it.bridgeDraftId?.takeUnless { draft -> draft == id }) } ?: return@launch
            _uiState.value = _uiState.value.copy(selected = carry, note = note, pitch = if (carry) _uiState.value.pitch else null)
            if (carry) haptics?.beadTick()
        }
    }

    /** Releases the finished session so Home and the next start see an idle controller. */
    fun dismiss() = controller.dismissFinished()
}
