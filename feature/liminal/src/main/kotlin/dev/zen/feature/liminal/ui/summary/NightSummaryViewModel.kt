package dev.zen.feature.liminal.ui.summary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.IoDispatcher
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.data.VoiceMemoPlayer
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.SweetSpot
import dev.zen.feature.liminal.domain.SweetSpots
import dev.zen.feature.liminal.session.LiminalController
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One voice memo row; [durationMs] is `null` until read (or when the file is unreadable). */
data class VoiceMemoItem(
    val name: String,
    val atWall: Long,
    val durationMs: Long?,
)

/** The memo loaded in the player. */
data class MemoPlayback(
    val name: String,
    val positionMs: Long,
    val playing: Boolean,
)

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
    /** Dark-screen voice memos (plan 0003 §3), oldest first. */
    val memos: List<VoiceMemoItem> = emptyList(),
    val playback: MemoPlayback? = null,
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
    private val player: VoiceMemoPlayer,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val sessionId: Long = savedStateHandle.get<Long>(ARG_SESSION_ID) ?: 0L
    private val noteDraft = MutableStateFlow<String?>(null)
    private val adopted = MutableStateFlow<Set<Long>>(emptySet())
    private var noteSaveJob: Job? = null
    private val durations = MutableStateFlow<Map<String, Long?>>(emptyMap())
    private val playback = MutableStateFlow<MemoPlayback?>(null)
    private var progressJob: Job? = null

    private val record: StateFlow<Loaded?> =
        source()
            .flatMapLatest { it }
            .map { Loaded(it) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val memoState = combine(durations, playback) { known, playing -> known to playing }

    val uiState: StateFlow<NightSummaryUiState> =
        combine(record, profiles.observeProfiles(), noteDraft, adopted, memoState) { loaded, list, draft, adoptedCues, (known, playing) ->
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
                    memos = night?.voiceMemos.orEmpty().mapNotNull { event -> event.audioMemo?.let { VoiceMemoItem(it, event.atWall, known[it]) } },
                    playback = playing,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), NightSummaryUiState())

    init {
        // Memo lengths are read from the files once, off the main thread.
        viewModelScope.launch {
            record.collect { loaded ->
                val names = loaded?.record?.voiceMemos.orEmpty().mapNotNull { it.audioMemo }.filter { it !in durations.value }
                names.forEach { name ->
                    val length = withContext(io) { player.durationOf(name) }
                    durations.value = durations.value + (name to length)
                }
            }
        }
    }

    /** Plays [name] (from where it was left, or the start) or pauses it; one memo at a time. */
    fun toggleMemo(name: String) {
        val current = playback.value
        if (current?.name == name && current.playing) {
            player.pause()
            stopProgress()
            playback.value = current.copy(positionMs = player.positionMs(), playing = false)
            return
        }
        val length = durations.value[name]
        val from = current?.takeIf { it.name == name }?.positionMs?.takeIf { length == null || it < length } ?: 0L
        val started =
            player.play(name, from) {
                stopProgress()
                playback.value = MemoPlayback(name, positionMs = 0L, playing = false)
            }
        if (!started) {
            playback.value = null
            return
        }
        playback.value = MemoPlayback(name, from, playing = true)
        progressJob?.cancel()
        progressJob =
            viewModelScope.launch {
                while (playback.value?.playing == true) {
                    delay(PROGRESS_MS)
                    playback.value = playback.value?.takeIf { it.playing }?.copy(positionMs = player.positionMs())
                }
            }
    }

    /** Scrubber: moves [name] to [positionMs]; a memo not yet loaded starts there when played. */
    fun seekMemo(name: String, positionMs: Long) {
        val current = playback.value
        if (current?.name == name) {
            player.seekTo(positionMs)
            playback.value = current.copy(positionMs = positionMs)
        } else {
            if (current?.playing == true) player.pause()
            stopProgress()
            playback.value = MemoPlayback(name, positionMs, playing = false)
        }
    }

    /** Swipe-to-delete: removes the memo file; its bookmark stays on the night. */
    fun deleteMemo(name: String) {
        if (playback.value?.name == name) {
            stopProgress()
            player.release()
            playback.value = null
        }
        appScope.launch { history.deleteMemo(name) }
    }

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
        stopProgress()
        player.release()
        if (noteSaveJob?.isActive == true) {
            noteSaveJob?.cancel()
            appScope.launch { flushNote() }
        }
    }

    private fun stopProgress() {
        progressJob?.cancel()
        progressJob = null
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
        private const val PROGRESS_MS = 200L
    }
}
