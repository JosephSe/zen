package dev.zen.feature.liminal.ui.summary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.IoDispatcher
import dev.zen.core.common.PendingDeletion
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.common.ThemeMode
import dev.zen.core.datastore.RecallDraftStore
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.designsystem.theme.releasedDaytimeSettings
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.data.PracticeLogRepository
import dev.zen.feature.liminal.data.SleepStageSource
import dev.zen.feature.liminal.data.VoiceMemoPlayer
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.JournalSurface
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.NightTrace
import dev.zen.feature.liminal.domain.NightTraceBuilder
import dev.zen.feature.liminal.domain.PracticeSit
import dev.zen.feature.liminal.domain.RecallStatus
import dev.zen.feature.liminal.domain.RemHitRate
import dev.zen.feature.liminal.domain.RemWindowAdvisor
import dev.zen.feature.liminal.domain.SleepBandKind
import dev.zen.feature.liminal.domain.SleepStage
import dev.zen.feature.liminal.domain.SleepStageInterval
import dev.zen.feature.liminal.domain.SweetSpot
import dev.zen.feature.liminal.domain.SweetSpots
import dev.zen.feature.liminal.domain.journalSurface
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/** One voice memo row; [durationMs] is `null` until read (or when the file is unreadable). */
data class VoiceMemoItem(
    val name: String,
    val atWall: Long,
    val durationMs: Long?,
    val eventId: Long,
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
    /** The memo just deleted; non-null while the Undo snackbar should show. */
    val pendingMemoDelete: VoiceMemoItem? = null,
    /** Wearable sleep via Health Connect (plan 0003 §4.2); strictly opt-in. */
    val health: HealthAccess = HealthAccess.UNAVAILABLE,
    /** The sleep read was just refused. */
    val healthDenied: Boolean = false,
    /** `null` until read; empty when Health Connect has nothing for this night. */
    val sleepStages: List<SleepStageInterval>? = null,
    /** Save, Later, or Show evidence has opened the trace for an unanswered night. */
    val evidenceRequested: Boolean = false,
    /** Aligned tracks. Null keeps the older chart for callers that have not built one. */
    val trace: NightTrace? = null,
    /** Wall time of the sleep read that produced [sleepStages]. Null until a read returns. */
    val sleepReadAtWall: Long? = null,
) {
    val surface: JournalSurface
        get() = journalSurface(record?.recallStatus ?: RecallStatus.UNKNOWN, evidenceRequested)

    /**
     * Ghost chimes inside a selected, known stage. A night that still needs a source, and Unknown
     * bands, are left out. This is the legacy fraction, scored on the assembled trace.
     */
    val remHitRate: RemHitRate?
        get() {
            val night = record ?: return null
            val built = trace
            val intervals =
                if (built != null) {
                    if (!built.sleepRead || built.sleep.needsChoice) return null
                    built.sleepBands.filter { it.kind != SleepBandKind.UNKNOWN }.map { band ->
                        SleepStageInterval(band.startWall, band.endWall, band.kind.toStage())
                    }
                } else {
                    sleepStages?.takeIf { it.isNotEmpty() } ?: return null
                }
            if (intervals.isEmpty()) return null
            return RemWindowAdvisor.hitRate(night, intervals)
        }
}

private fun SleepBandKind.toStage(): SleepStage = when (this) {
    SleepBandKind.AWAKE -> SleepStage.AWAKE
    SleepBandKind.REM -> SleepStage.REM
    SleepBandKind.LIGHT -> SleepStage.LIGHT
    SleepBandKind.DEEP -> SleepStage.DEEP
    SleepBandKind.UNKNOWN -> SleepStage.UNKNOWN
}

/**
 * Morning Correlation Summary (plan 0002 §6). `sessionId == 0` means "the night that just ended":
 * it waits for the controller to log it, or falls back to the newest logged night.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NightSummaryViewModel
constructor(
    savedStateHandle: SavedStateHandle,
    private val controller: LiminalController,
    private val history: NightHistoryRepository,
    private val profiles: AcousticProfileRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
    private val player: VoiceMemoPlayer,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    private val sleep: SleepStageSource,
    private val drafts: RecallDraftStore = RecallDraftStore.None,
    private val settings: SettingsRepository? = null,
    private val practiceLog: PracticeLogRepository? = null,
    /** Breaks a constructor-delegation cycle: Hilt's constructor does not declare this parameter. */
    @Suppress("UNUSED_PARAMETER")
    marker: Unit = Unit,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        controller: LiminalController,
        history: NightHistoryRepository,
        profiles: AcousticProfileRepository,
        @ApplicationScope appScope: CoroutineScope,
        player: VoiceMemoPlayer,
        @IoDispatcher io: CoroutineDispatcher,
        sleep: SleepStageSource,
        drafts: RecallDraftStore,
        settings: SettingsRepository,
        practiceLog: PracticeLogRepository,
    ) : this(
        savedStateHandle,
        controller,
        history,
        profiles,
        appScope,
        player,
        io,
        sleep,
        drafts,
        settings,
        practiceLog,
        marker = Unit,
    )

    private val sessionId: Long = savedStateHandle.get<Long>(ARG_SESSION_ID) ?: 0L
    private val noteDraft = MutableStateFlow<String?>(null)

    /** Tags as last chosen here; ahead of Room until the save comes back. */
    private val tagsDraft = MutableStateFlow<Set<NightTag>?>(null)
    private val persistedDraft = MutableStateFlow("")
    private val evidenceRequested = MutableStateFlow(false)
    private val preferredOrigin = MutableStateFlow<String?>(null)
    private val practiceSits = MutableStateFlow<List<PracticeSit>>(emptyList())
    private var pendingDraftNightId: Long? = null
    private var pendingDraftText: String? = null

    private data class RecallDraftState(
        val typed: String?,
        val tags: Set<NightTag>?,
        val persisted: String,
        val evidence: Boolean,
        val origin: String?,
        val sits: List<PracticeSit>,
    )

    private val recallState =
        combine(
            combine(noteDraft, tagsDraft, persistedDraft, ::Triple),
            combine(evidenceRequested, preferredOrigin, practiceSits, ::Triple),
        ) { (typed, tags, persisted), (evidence, origin, sits) ->
            RecallDraftState(typed, tags, persisted, evidence, origin, sits)
        }

    /** Journal saves run one at a time and each writes the latest note and tags, so none undoes another. */
    private val journalMutex = Mutex()
    private var lastSavedJournal: Triple<Long, String, Set<NightTag>>? = null
    private val adopted = MutableStateFlow<Set<Long>>(emptySet())
    private var noteSaveJob: Job? = null
    private var pendingNoteSave = false
    private val durations = MutableStateFlow<Map<String, Long?>>(emptyMap())
    private val playback = MutableStateFlow<MemoPlayback?>(null)
    private var playJob: Job? = null
    private var progressJob: Job? = null
    private val health = MutableStateFlow(sleep.access())
    private val healthDenied = MutableStateFlow(false)

    /** Bumped to read the stages again with the permission unchanged. */
    private val healthReads = MutableStateFlow(0)
    private val stages = MutableStateFlow<List<SleepStageInterval>?>(null)
    private val sleepReadAt = MutableStateFlow<Long?>(null)

    /** File names of deleted memos, by their Undo key: the bookmark's wall time. */
    private val deletedNames = ConcurrentHashMap<Long, String>()

    // The recording is only unlinked once Undo is no longer offered, on the app scope so the
    // delete still lands after the screen closes.
    private val deletion = PendingDeletion(appScope) { id -> deletedNames.remove(id)?.let { history.deleteMemo(id, it) } }

    private val record: StateFlow<Loaded?> =
        source()
            .flatMapLatest { it }
            .map { Loaded(it) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val memoState = combine(durations, playback, deletion.hiddenIds, deletion.pendingId, ::MemoState)

    private val extras =
        combine(memoState, health, healthDenied, stages, sleepReadAt) { memo, access, denied, read, readAt ->
            Extras(memo, access, denied && access != HealthAccess.GRANTED, read, readAt)
        }

    val uiState: StateFlow<NightSummaryUiState> =
        combine(record, profiles.observeProfiles(), recallState, adopted, extras) { loaded, list, recall, adoptedCues, extra ->
            val night = loaded?.record?.let { saved -> recall.tags?.let { saved.copy(tags = it) } ?: saved }
            if (loaded == null) {
                NightSummaryUiState()
            } else {
                val memos =
                    night?.voiceMemos.orEmpty().mapNotNull { event ->
                        event.audioMemo?.let { VoiceMemoItem(it, event.atWall, extra.memo.durations[it], event.rowId) }
                    }
                NightSummaryUiState(
                    loading = false,
                    record = night,
                    sweetSpots = night?.let { SweetSpots.find(it.events) }.orEmpty(),
                    profile = night?.takeUnless { it.carried }?.let { n -> list.firstOrNull { it.name == n.profileName } },
                    noteInput =
                    when {
                        recall.typed != null -> recall.typed
                        night?.recallStatus == RecallStatus.COMPLETE -> night.notes
                        recall.persisted.isNotEmpty() -> recall.persisted
                        else -> night?.notes.orEmpty()
                    },
                    adoptedCues = adoptedCues,
                    memos = memos.filterNot { it.eventId in extra.memo.hidden },
                    playback = extra.memo.playback,
                    pendingMemoDelete = memos.firstOrNull { it.eventId == extra.memo.pending },
                    health = extra.health,
                    healthDenied = extra.healthDenied,
                    sleepStages = extra.stages,
                    evidenceRequested = recall.evidence,
                    sleepReadAtWall = extra.readAt,
                    trace =
                    night?.let { current ->
                        NightTraceBuilder.build(
                            night = current,
                            sits = recall.sits,
                            sleepIntervals = extra.stages.orEmpty(),
                            preferredOriginId = recall.origin,
                            sleepRead = extra.stages != null,
                        )
                    },
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), NightSummaryUiState())

    init {
        addCloseable { deletion.commitPending() }
        // Wearable stages are read once per night and whenever the sleep read is allowed.
        viewModelScope.launch {
            combine(record.map { it?.record }.distinctUntilChangedBy { it?.id }, health, healthReads) { night, access, _ -> night to access }
                .collectLatest { (night, access) ->
                    val read =
                        if (night == null || access != HealthAccess.GRANTED) {
                            null
                        } else {
                            val (from, to) = RemWindowAdvisor.windowOf(night)
                            RemWindowAdvisor.stagesFor(night, sleep.stages(from, to))
                        }
                    stages.value = read
                    sleepReadAt.value = if (read == null) null else System.currentTimeMillis()
                }
        }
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
        viewModelScope.launch {
            record
                .map { it?.record?.id }
                .distinctUntilChanged()
                .flatMapLatest { id -> if (id == null) flowOf("") else drafts.observeDraft(id) }
                .collect { persistedDraft.value = it }
        }
        viewModelScope.launch {
            record
                .map { it?.record?.id }
                .distinctUntilChanged()
                .flatMapLatest { id -> if (id == null) flowOf(null) else drafts.observePreferredOrigin(id) }
                .collect { preferredOrigin.value = it }
        }
        viewModelScope.launch {
            (practiceLog?.observeSits() ?: flowOf(emptyList())).collect { practiceSits.value = it }
        }
    }

    /** Plays [name] (from where it was left, or the start) or pauses it; one memo at a time. */
    fun toggleMemo(name: String) {
        val current = playback.value
        if (current?.name == name && current.playing) {
            pauseMemo()
            return
        }
        val length = durations.value[name]
        val from = current?.takeIf { it.name == name }?.positionMs?.takeIf { length == null || it < length } ?: 0L
        haltPlayback()
        playback.value = MemoPlayback(name, from, playing = true)
        playJob =
            viewModelScope.launch {
                val started =
                    player.play(
                        name,
                        from,
                        onComplete = {
                            stopProgress()
                            playback.value = MemoPlayback(name, positionMs = 0L, playing = false)
                        },
                        onInterrupted = ::pauseMemo,
                    )
                if (!started) {
                    playback.value = null
                    return@launch
                }
                // A scrub made while the file was still being prepared.
                playback.value?.positionMs?.takeIf { it != from }?.let(player::seekTo)
                followProgress()
            }
    }

    /** Pauses whatever is playing or about to play: a tap, leaving the app, or lost audio focus. */
    fun pauseMemo() {
        val current = playback.value?.takeIf { it.playing } ?: return
        val preparing = playJob?.isActive == true
        haltPlayback()
        playback.value = current.copy(positionMs = if (preparing) current.positionMs else player.positionMs(), playing = false)
    }

    /** Scrubber: moves [name] to [positionMs]; a memo not yet loaded starts there when played. */
    fun seekMemo(name: String, positionMs: Long) {
        val current = playback.value
        if (current?.name == name) {
            player.seekTo(positionMs)
            playback.value = current.copy(positionMs = positionMs)
        } else {
            haltPlayback()
            playback.value = MemoPlayback(name, positionMs, playing = false)
        }
    }

    private fun haltPlayback() {
        playJob?.cancel()
        playJob = null
        stopProgress()
        if (playback.value?.playing == true) player.pause()
    }

    private fun followProgress() {
        progressJob =
            viewModelScope.launch {
                while (playback.value?.playing == true) {
                    delay(PROGRESS_MS)
                    playback.value = playback.value?.takeIf { it.playing }?.copy(positionMs = player.positionMs())
                }
            }
    }

    /** Hides the memo and offers Undo; the file goes only when that offer does. Its bookmark stays. */
    fun deleteMemo(id: Long) {
        val name = record.value?.record?.voiceMemos?.firstOrNull { it.rowId == id }?.audioMemo ?: return
        if (playback.value?.name == name) {
            haltPlayback()
            player.release()
            playback.value = null
        }
        deletedNames[id] = name
        deletion.request(id)
    }

    fun undoDeleteMemo(eventId: Long) = deletion.undo(eventId)

    /** The Undo snackbar for the memo with [eventId] went away without Undo. */
    fun commitDeleteMemo(eventId: Long) = deletion.commitPending(eventId)

    fun onTagToggled(tag: NightTag) {
        val night = record.value?.record ?: return
        val current = tagsDraft.value ?: night.tags
        tagsDraft.value = if (tag in current) current - tag else current + tag
        // The save below carries the note as typed so far, so the pending note save is not needed.
        pendingNoteSave = false
        noteSaveJob?.cancel()
        saveJournal()
    }

    fun onNoteChange(note: String) {
        noteDraft.value = note
        noteSaveJob?.cancel()
        val night = record.value?.record
        if (night?.recallStatus == RecallStatus.COMPLETE) {
            pendingNoteSave = true
            pendingDraftNightId = null
            pendingDraftText = null
            noteSaveJob =
                viewModelScope.launch {
                    delay(NOTE_SAVE_DELAY_MS)
                    pendingNoteSave = false
                    saveJournal()
                }
        } else {
            pendingNoteSave = false
            pendingDraftNightId = night?.id
            pendingDraftText = note
            val nightId = night?.id ?: return
            noteSaveJob =
                viewModelScope.launch {
                    delay(NOTE_SAVE_DELAY_MS)
                    pendingDraftNightId = null
                    pendingDraftText = null
                    drafts.saveDraft(nightId, noteDraft.value ?: note, System.currentTimeMillis())
                }
        }
    }

    /** Makes the cue's level the profile's default Ghost Chime level (floor unchanged, boost adjusted). */
    fun adopt(spot: SweetSpot) {
        val profile = uiState.value.profile ?: return
        val level = spot.cue.levelDb ?: return
        adopted.value = adopted.value + spot.cue.atWall
        appScope.launch { profiles.update(profile.copy(cueBoostDb = SweetSpots.boostFor(level, profile))) }
    }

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

    /** Releases the finished night so Home and the next start see an idle controller. */
    fun dismiss() = controller.dismissFinished()

    fun editBookmark(uuid: String, tag: PhenomenonTag?, detail: String?) {
        val night = record.value?.record ?: return
        appScope.launch { history.editBookmark(night.id, uuid, tag?.name, detail?.trim()?.ifBlank { null }) }
    }

    fun familiar(answer: Boolean?) {
        val night = record.value?.record ?: return
        if (night.carried) appScope.launch { history.familiar(night.id, answer) }
    }

    /** Confirms the typed or restored draft as the night's notes. */
    fun saveRecall() {
        val night = record.value?.record ?: return
        val notes = noteDraft.value ?: persistedDraft.value.takeIf { it.isNotEmpty() } ?: night.notes
        pendingDraftNightId = null
        pendingDraftText = null
        noteSaveJob?.cancel()
        appScope.launch {
            history.saveRecall(night.id, notes, RecallStatus.COMPLETE)
            drafts.saveDraft(night.id, "", System.currentTimeMillis())
            drafts.clearPrompt(night.id)
        }
    }

    /** Leaves the committed notes alone, keeps the draft, and clears the Sanctum line. */
    fun deferRecall() {
        val night = record.value?.record ?: return
        val draft = noteDraft.value
        pendingDraftNightId = null
        pendingDraftText = null
        noteSaveJob?.cancel()
        appScope.launch {
            if (draft != null) drafts.saveDraft(night.id, draft, System.currentTimeMillis())
            history.saveRecall(night.id, night.notes, RecallStatus.LATER)
            drafts.clearPrompt(night.id)
        }
    }

    fun showEvidence() {
        evidenceRequested.value = true
    }

    /**
     * Releases Night Amber on this journal night. Inside the night window, auto night amber turns
     * off so the clock does not restore it. An explicit Night Amber theme returns to Calm dark.
     */
    fun useDaytimeLight() {
        val repository = settings ?: return
        appScope.launch {
            repository.update { current ->
                val (theme, auto) =
                    releasedDaytimeSettings(
                        theme = current.theme,
                        autoNightAmber = current.autoNightAmber,
                        schedule = current.nightWindowSchedule,
                        now = LocalTime.now(),
                        restoredTheme = ThemeMode.CALM_DARK,
                    )
                current.copy(theme = theme, autoNightAmber = auto, nightSafeLatched = false)
            }
        }
    }

    fun chooseOrigin(originId: String) {
        val id = record.value?.record?.id ?: return
        preferredOrigin.value = originId
        appScope.launch { drafts.setPreferredOrigin(id, originId) }
    }

    override fun onCleared() {
        stopProgress()
        player.release()
        // viewModelScope is already cancelled before onCleared() runs, so check the flag rather than the Job.
        if (pendingNoteSave) {
            pendingNoteSave = false
            saveJournal()
        }
        val draftId = pendingDraftNightId
        val draftText = pendingDraftText
        if (draftId != null && draftText != null) {
            pendingDraftNightId = null
            pendingDraftText = null
            appScope.launch { drafts.saveDraft(draftId, draftText, System.currentTimeMillis()) }
        }
    }

    private fun stopProgress() {
        progressJob?.cancel()
        progressJob = null
    }

    /** Writes the latest note and tags; on the app scope, so a save still lands after the screen closes. */
    private fun saveJournal() {
        appScope.launch {
            journalMutex.withLock {
                val night = record.value?.record ?: return@withLock
                val notes =
                    if (night.recallStatus == RecallStatus.COMPLETE) {
                        noteDraft.value ?: night.notes
                    } else {
                        night.notes
                    }
                val tags = tagsDraft.value ?: night.tags
                val saved = lastSavedJournal?.takeIf { it.first == night.id }
                val savedNotes = saved?.second ?: night.notes
                val savedTags = saved?.third ?: night.tags
                if (notes != savedNotes || tags != savedTags) {
                    history.saveJournal(night.id, notes, tags)
                    lastSavedJournal = Triple(night.id, notes, tags)
                }
            }
        }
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

    private data class MemoState(
        val durations: Map<String, Long?>,
        val playback: MemoPlayback?,
        val hidden: Set<Long>,
        val pending: Long?,
    )

    private data class Extras(
        val memo: MemoState,
        val health: HealthAccess,
        val healthDenied: Boolean,
        val stages: List<SleepStageInterval>?,
        val readAt: Long?,
    )

    companion object {
        /** Matches the property name of `NightSummaryRoute.sessionId`. */
        const val ARG_SESSION_ID = "sessionId"
        const val NOTE_SAVE_DELAY_MS = 500L
        private const val PROGRESS_MS = 200L
    }
}
