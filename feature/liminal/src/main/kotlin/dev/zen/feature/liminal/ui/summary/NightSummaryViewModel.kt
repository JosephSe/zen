package dev.zen.feature.liminal.ui.summary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.ApplicationScope
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.SweetSpot
import dev.zen.feature.liminal.domain.SweetSpots
import dev.zen.feature.liminal.session.LiminalController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NightSummaryUiState(
    val loading: Boolean = true,
    /** `null` once loaded means there is nothing to summarize. */
    val record: NightRecord? = null,
    val sweetSpots: List<SweetSpot> = emptyList(),
    /** The profile the night used (matched by name); `null` hides "Use this level". */
    val profile: AcousticProfile? = null,
    val noteInput: String = "",
    /** `atWall` of cues whose level was adopted as the profile default. */
    val adoptedCues: Set<Long> = emptySet(),
)

/**
 * Morning Correlation Summary (plan 0002 §6). `sessionId == 0` means "the night that just ended":
 * it waits for the controller to log it, or falls back to the newest logged night.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NightSummaryViewModel
@Inject
constructor(
    savedStateHandle: SavedStateHandle,
    private val controller: LiminalController,
    private val history: NightHistoryRepository,
    private val profiles: AcousticProfileRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val sessionId: Long = savedStateHandle.get<Long>(ARG_SESSION_ID) ?: 0L
    private val noteDraft = MutableStateFlow<String?>(null)
    private val adopted = MutableStateFlow<Set<Long>>(emptySet())
    private var noteSaveJob: Job? = null

    private val record: StateFlow<Loaded?> =
        source()
            .flatMapLatest { it }
            .map { Loaded(it) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val uiState: StateFlow<NightSummaryUiState> =
        combine(record, profiles.observeProfiles(), noteDraft, adopted) { loaded, list, draft, adoptedCues ->
            val night = loaded?.record
            if (loaded == null) {
                NightSummaryUiState()
            } else {
                NightSummaryUiState(
                    loading = false,
                    record = night,
                    sweetSpots = night?.let { SweetSpots.find(it.events) }.orEmpty(),
                    profile = night?.let { n -> list.firstOrNull { it.name == n.profileName } },
                    noteInput = draft ?: night?.notes.orEmpty(),
                    adoptedCues = adoptedCues,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), NightSummaryUiState())

    fun onTagToggled(tag: NightTag) {
        val night = record.value?.record ?: return
        val tags = if (tag in night.tags) night.tags - tag else night.tags + tag
        val notes = noteDraft.value ?: night.notes
        appScope.launch { history.saveJournal(night.id, notes, tags) }
    }

    fun onNoteChange(note: String) {
        noteDraft.value = note
        noteSaveJob?.cancel()
        noteSaveJob =
            viewModelScope.launch {
                delay(NOTE_SAVE_DELAY_MS)
                flushNote()
            }
    }

    /** Makes the cue's level the profile's default Ghost Chime level (floor unchanged, boost adjusted). */
    fun adopt(spot: SweetSpot) {
        val profile = uiState.value.profile ?: return
        val level = spot.cue.levelDb ?: return
        adopted.value = adopted.value + spot.cue.atWall
        appScope.launch { profiles.update(profile.copy(cueBoostDb = SweetSpots.boostFor(level, profile))) }
    }

    /** Releases the finished night so Home and the next start see an idle controller. */
    fun dismiss() = controller.dismissFinished()

    override fun onCleared() {
        if (noteSaveJob?.isActive == true) {
            noteSaveJob?.cancel()
            appScope.launch { flushNote() }
        }
    }

    private suspend fun flushNote() {
        val night = record.value?.record ?: return
        val note = noteDraft.value ?: return
        if (note != night.notes) history.saveJournal(night.id, note, night.tags)
    }

    private fun source(): Flow<Flow<NightRecord?>> = flow {
        val finished = controller.night.value?.runtime?.takeIf { it.isFinished }
        emit(
            when {
                sessionId > 0L -> history.observeNight(sessionId)

                // Published before it is logged: wait for the row instead of showing an older night.
                finished != null -> history.observeNightStartedAt(finished.startedWall).filterNotNull()

                else -> history.latestId()?.let(history::observeNight) ?: flowOf(null)
            },
        )
    }

    private data class Loaded(val record: NightRecord?)

    companion object {
        /** Matches the property name of `NightSummaryRoute.sessionId`. */
        const val ARG_SESSION_ID = "sessionId"
        const val NOTE_SAVE_DELAY_MS = 500L
    }
}
