package dev.zen.feature.sequences.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.BellPlayer
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.audio.PranicWavePlayer
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.Clock
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.toBellPlayback
import dev.zen.feature.sequences.data.SequenceRepository
import dev.zen.feature.sequences.data.toCue
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.CadenceTransfer
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.convertTo
import dev.zen.feature.sequences.domain.sanitized
import dev.zen.feature.sequences.domain.toCue
import dev.zen.feature.sequences.domain.waveConfig
import dev.zen.feature.sequences.domain.withWave
import dev.zen.feature.sequences.ui.mutedBellOutput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.time.Duration

/**
 * Owns the editor buffer (plan §4.4).
 *
 * The sequence is read from Room **once**; afterwards the buffer is the source of truth and is
 * written out with a 500 ms debounce. Room updates are never collected back into the buffer, so
 * text cursors, focus and drags are never disturbed. A new sequence stays an in-memory draft
 * until the first edit or Start.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SequenceEditorViewModel private constructor(
    private val savedStateHandle: SavedStateHandle,
    private val repository: SequenceRepository,
    private val settingsRepository: SettingsRepository,
    private val bellPlayer: BellPlayer,
    private val wavePlayer: PranicWavePlayer?,
    private val haptics: HapticCuePlayer?,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
    private val clock: Clock,
    @Suppress("UNUSED_PARAMETER") marker: Int,
    private val coordinator: ActivePracticeCoordinator? = null,
) : ViewModel(),
    SequenceEditorActions {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        repository: SequenceRepository,
        settingsRepository: SettingsRepository,
        bellPlayer: BellPlayer,
        wavePlayer: PranicWavePlayer,
        haptics: HapticCuePlayer,
        @ApplicationScope applicationScope: CoroutineScope,
        clock: Clock,
        coordinator: ActivePracticeCoordinator,
    ) : this(savedStateHandle, repository, settingsRepository, bellPlayer, wavePlayer, haptics, applicationScope, clock, 0, coordinator)

    /** 6-argument constructor preserved for existing SequenceEditorViewModel unit tests. */
    constructor(
        savedStateHandle: SavedStateHandle,
        repository: SequenceRepository,
        settingsRepository: SettingsRepository,
        bellPlayer: BellPlayer,
        applicationScope: CoroutineScope,
        clock: Clock,
    ) : this(savedStateHandle, repository, settingsRepository, bellPlayer, null, null, applicationScope, clock, 1)
    private val requestedId = SequenceId(savedStateHandle.get<Long>(ARG_SEQUENCE_ID) ?: 0L)

    private val _uiState = MutableStateFlow(SequenceEditorUiState())
    val uiState: StateFlow<SequenceEditorUiState> = _uiState.asStateFlow()

    private val saveMutex = Mutex()

    @Volatile private var savedRevision = 0L
    private var meta = PersistedMeta()
    private var nextKey = 0L

    @Volatile private var previewJob: Job? = null

    @Volatile private var wavePreviewJob: Job? = null

    /** Earlier versions of the buffer for Undo; touched only on the main thread. */
    private val history = EditHistory<EditorSnapshot>()

    /** Stage ids Room assigned, by uiKey, so an undo to a snapshot taken before a save keeps them. */
    private val assignedIds = ConcurrentHashMap<String, StageId>()

    /** Wave settings of stages whose wave was switched off, so switching it back on restores them. */
    private val parkedWaves = ConcurrentHashMap<String, PranicWaveConfig>()

    init {
        viewModelScope.launch {
            load()
            launch { observeMutedOutput() }
            _uiState
                .map { it.revision }
                .distinctUntilChanged()
                .filter { it > 0L }
                .debounce(AUTOSAVE_DEBOUNCE_MS)
                .collect { persist() }
        }
    }

    override fun setName(name: String) = edit(group = "name") { it.copy(name = name) }

    override fun addStage() = edit { state ->
        if (!state.canAddStage) return@edit state
        val stage =
            Stage(
                id = StageId.NEW,
                name = "",
                spec = StageSpec.Timed(SequenceRules.DEFAULT_STAGE_DURATION),
                endBell = state.defaultStageBell,
            )
        state.copy(stages = state.stages + EditorStage(newKey(), stage))
    }

    /** Blocked when only one stage remains (a sequence always has 1..50 stages). */
    override fun removeStage(uiKey: String) = edit { state ->
        if (!state.canDeleteStage) return@edit state
        state.copy(stages = state.stages.filterNot { it.uiKey == uiKey })
    }

    override fun moveStage(fromKey: String, toKey: String) = edit { state -> state.moving(fromKey, toKey) }

    override fun dragStage(fromKey: String, toKey: String) {
        val prevStages = _uiState.value.stages
        edit(group = "drag:$fromKey", untilBroken = true) { state -> state.moving(fromKey, toKey) }
        if (_uiState.value.stages != prevStages) {
            haptics?.beadTick()
        }
    }

    override fun endStageDrag() = history.breakBurst()

    private fun SequenceEditorUiState.moving(fromKey: String, toKey: String): SequenceEditorUiState {
        val from = stages.indexOfFirst { it.uiKey == fromKey }
        val to = stages.indexOfFirst { it.uiKey == toKey }
        if (from < 0 || to < 0 || from == to) return this
        return copy(stages = stages.toMutableList().apply { add(to, removeAt(from)) })
    }

    override fun setStageName(uiKey: String, name: String) = editStage(uiKey, group = "stage-name:$uiKey") { it.copy(name = name) }

    /** A burst on one field (a stepper, a slider) is one Undo step; a different field or a structural change is another. */
    override fun setStageSpec(uiKey: String, spec: StageSpec) {
        val current = _uiState.value.stages.firstOrNull { it.uiKey == uiKey }?.stage?.spec
        val field = current?.let { specEditField(it, spec) }
        editStage(uiKey, group = field?.let { "stage-spec:$uiKey:$it" }) { it.copy(spec = spec) }
    }

    override fun setStageKind(uiKey: String, kind: StageKind) = editStage(uiKey) { it.copy(spec = it.spec.convertTo(kind)) }

    override fun setStageWaveEnabled(uiKey: String, enabled: Boolean) = editStage(uiKey) { stage ->
        val current = stage.spec.waveConfig
        when {
            enabled && current == null -> stage.copy(spec = stage.spec.withWave(parkedWaves[uiKey] ?: PranicWaveConfig()))

            !enabled && current != null -> {
                parkedWaves[uiKey] = current
                stage.copy(spec = stage.spec.withWave(null))
            }

            else -> stage
        }
    }

    override fun setStageWave(uiKey: String, wave: PranicWaveConfig) = editStage(uiKey, group = "stage-wave:$uiKey") { stage ->
        if (stage.spec.waveConfig == null) stage else stage.copy(spec = stage.spec.withWave(wave.sanitized()))
    }

    override fun setAutoCountFromWave(uiKey: String, enabled: Boolean) = editStage(uiKey) { stage ->
        val spec = stage.spec
        if (spec is StageSpec.Count && spec.wave != null) stage.copy(spec = spec.copy(autoCountFromWave = enabled)) else stage
    }

    /** Applies the Last Stage Bell Rule: the last stage edits the sequence final bell. */
    override fun setStageBell(uiKey: String, bell: Bell) = edit(group = "stage-bell:$uiKey", subject = uiKey) { state ->
        val index = state.stages.indexOfFirst { it.uiKey == uiKey }
        when {
            index < 0 -> state

            state.isFinalBellStage(index) -> state.copy(finalBell = bell)

            else ->
                state.copy(
                    stages =
                    state.stages.toMutableList().apply {
                        set(index, this[index].copy(stage = this[index].stage.copy(endBell = bell)))
                    },
                )
        }
    }

    override fun setPrepDuration(duration: Duration) = edit(group = "prep") { it.copy(prepDuration = duration) }

    override fun setStartBellEnabled(enabled: Boolean) = edit { state ->
        when {
            enabled && state.startBell == null -> state.copy(startBell = state.defaultStageBell)
            !enabled -> state.copy(startBell = null)
            else -> state
        }
    }

    override fun setStartBell(bell: Bell) = edit(group = "start-bell") { it.copy(startBell = bell) }

    override fun setFinalBell(bell: Bell) = edit(group = "final-bell") { it.copy(finalBell = bell) }

    override fun setHarmonicProgression(enabled: Boolean) = edit { it.copy(harmonicProgression = enabled) }

    override fun setBridge(choice: String?) = edit { it.copy(bridgeChoice = choice) }

    /** Restores the buffer from before the newest step; the change is autosaved like any edit. */
    override fun undo() {
        if (!_uiState.value.isEditable) return
        val previous = history.undo() ?: return
        _uiState.update { state ->
            state.restoring(previous.withAssignedIds()).copy(
                revision = state.revision + 1,
                canUndo = history.canUndo,
                undoStageKey = history.nextSubject,
                undoGeneration = state.undoGeneration + 1,
            )
        }
    }

    override fun previewBell(bell: Bell) {
        previewJob?.cancel()
        val job =
            viewModelScope.launch(start = CoroutineStart.LAZY) {
                val playback = settingsRepository.settings.first().toBellPlayback()
                val carry = bell.soundId.startsWith(ResonanceCatalog.PREFIX)
                if (carry && coordinator?.activePractice?.value != ActivePracticeType.NONE) return@launch
                val settings = if (carry) playback.copy(attenuationDb = -24f, vibrateWithBell = false) else playback
                val ringing = bellPlayer.launch(bell.toCue(), settings)
                _uiState.update { it.copy(isBellPreviewPlaying = true) }
                try {
                    ringing.join()
                } finally {
                    ringing.cancel()
                }
            }
        previewJob = job
        job.invokeOnCompletion {
            if (previewJob === job) _uiState.update { it.copy(isBellPreviewPlaying = false) }
        }
        job.start()
    }

    override fun stopBellPreview() {
        previewJob?.cancel()
    }

    override fun previewWaveCycle(wave: PranicWaveConfig) {
        val player = wavePlayer ?: return
        stopWavePreview()
        previewJob?.cancel()
        val sanitized = wave.sanitized()
        val maxDurationMs = sanitized.cycleMs.coerceIn(1_000L, WAVE_PREVIEW_MAX_MS)
        wavePreviewJob =
            viewModelScope.launch {
                val playback = settingsRepository.settings.first().toBellPlayback()
                val startElapsed = clock.elapsedRealtime()
                player.start(sanitized.toCue(), playback, offsetMs = 0L)
                try {
                    while (true) {
                        val elapsed = (clock.elapsedRealtime() - startElapsed).coerceAtLeast(0L)
                        if (elapsed >= maxDurationMs) break
                        _uiState.update { it.copy(wavePreviewElapsedMs = elapsed) }
                        delay(WAVE_PREVIEW_TICK_MS)
                    }
                } finally {
                    player.stopWithFade(WAVE_PREVIEW_FADE_MS)
                    _uiState.update { it.copy(wavePreviewElapsedMs = null) }
                }
            }
    }

    override fun stopWavePreview() {
        val hadJob = wavePreviewJob != null
        wavePreviewJob?.cancel()
        wavePreviewJob = null
        if (hadJob) {
            wavePlayer?.stopWithFade(WAVE_PREVIEW_FADE_MS)
        }
        if (_uiState.value.wavePreviewElapsedMs != null) {
            _uiState.update { it.copy(wavePreviewElapsedMs = null) }
        }
    }

    /** Persists immediately (even an untouched draft) and then requests navigation to the session. */
    override fun start(depth: SadhanaDepth) = begin(depth, null)

    override fun startWithArrival(depth: SadhanaDepth, arrival: ArrivalPreludePlan) = begin(depth, arrival)

    private fun begin(depth: SadhanaDepth, arrival: ArrivalPreludePlan?) {
        viewModelScope.launch {
            val id = persist(force = true) ?: return@launch
            _uiState.update { it.copy(pendingStart = PendingStart(id, depth, arrival)) }
        }
    }

    fun onStartHandled() {
        _uiState.update { it.copy(pendingStart = null) }
    }

    override fun onCleared() {
        previewJob?.cancel()
        stopWavePreview()
        // viewModelScope is already cancelled here; flush any edit still inside the debounce window.
        if (_uiState.value.revision > savedRevision) {
            applicationScope.launch { persist() }
        }
    }

    /** Muted-stream warning for the selected output; started after [load] so it is never overwritten. */
    private suspend fun observeMutedOutput() {
        mutedBellOutput(settingsRepository, bellPlayer).collect { muted -> _uiState.update { it.copy(mutedOutput = muted) } }
    }

    private suspend fun load() {
        val settings = settingsRepository.settings.first()
        val defaultStageBell = Bell(soundId = settings.defaultStageBell)
        if (requestedId.isNew) {
            val firstStage =
                Stage(
                    id = StageId.NEW,
                    name = "",
                    spec = StageSpec.Timed(SequenceRules.DEFAULT_STAGE_DURATION),
                    endBell = defaultStageBell,
                )
            _uiState.value =
                SequenceEditorUiState(
                    isLoading = false,
                    stages = listOf(EditorStage(newKey(), firstStage)),
                    finalBell = Bell(soundId = settings.defaultFinalBell, strikes = 3),
                    defaultStageBell = defaultStageBell,
                )
            return
        }
        val sequence = repository.getSequence(requestedId)
        if (sequence == null) {
            CadenceTransfer.clear(requestedId.value)
            _uiState.value = SequenceEditorUiState(isLoading = false, notFound = true)
            return
        }
        meta = PersistedMeta(sortOrder = sequence.sortOrder, createdAt = sequence.createdAt)
        _uiState.value =
            SequenceEditorUiState(
                isLoading = false,
                sequenceId = sequence.id,
                name = sequence.name,
                stages = sequence.stages.map { EditorStage(newKey(), it) },
                prepDuration = sequence.prepDuration,
                startBell = sequence.startBell,
                finalBell = sequence.finalBell,
                harmonicProgression = sequence.harmonicProgression,
                bridgeChoice = sequence.bridgeChoice,
                defaultStageBell = defaultStageBell,
            )
    }

    /**
     * Writes the buffer if it changed since the last save. Runs non-cancellably so a save that
     * reached Room is always recorded (otherwise a flush could insert a new draft twice).
     * Only IDs flow back into the buffer; concurrent edits are preserved.
     */
    private suspend fun persist(force: Boolean = false): SequenceId? = withContext(NonCancellable) {
        saveMutex.withLock {
            val snapshot = _uiState.value
            if (!snapshot.isEditable) return@withLock null
            val upToDate = snapshot.revision == savedRevision && !snapshot.sequenceId.isNew
            if (upToDate || (!force && snapshot.revision == savedRevision)) {
                return@withLock snapshot.sequenceId.takeUnless { it.isNew }
            }
            val saved = repository.save(snapshot.toSequence(meta))
            // A new sequence now exists: after process death the editor must reopen it, not start another.
            if (snapshot.sequenceId.isNew) savedStateHandle[ARG_SEQUENCE_ID] = saved.id.value
            meta = PersistedMeta(sortOrder = saved.sortOrder, createdAt = saved.createdAt)
            savedRevision = snapshot.revision
            val assignedIds = snapshot.stages.map { it.uiKey }.zip(saved.stages.map { it.id }).toMap()
            this@SequenceEditorViewModel.assignedIds.putAll(assignedIds)
            _uiState.update { current ->
                current.copy(
                    sequenceId = saved.id,
                    stages =
                    current.stages.map { editorStage ->
                        val assigned = assignedIds[editorStage.uiKey]
                        if (editorStage.stage.id.isNew && assigned != null) {
                            editorStage.copy(stage = editorStage.stage.copy(id = assigned))
                        } else {
                            editorStage
                        }
                    },
                )
            }
            saved.id
        }
    }

    /**
     * Applies a user edit and records the previous buffer for Undo. Edits sharing a non-null [group]
     * in quick succession (typing, dragging, stepping) undo together.
     */
    private fun edit(
        group: String? = null,
        subject: String? = null,
        untilBroken: Boolean = false,
        transform: (SequenceEditorUiState) -> SequenceEditorUiState,
    ) {
        var before: SequenceEditorUiState? = null
        _uiState.update { state ->
            before = null
            if (!state.isEditable) return@update state
            val next = transform(state)
            // Nothing may grow a sit past the cap on stages it plays (a Repeat block's rounds or steps, a new stage).
            val tooLong = next.playedStages > SequenceRules.PLAYED_STAGES_MAX && next.playedStages > state.playedStages
            if (next == state || tooLong) {
                state
            } else {
                before = state
                next.copy(revision = state.revision + 1)
            }
        }
        val previous = before ?: return
        history.record(previous.snapshot(), group, clock.elapsedRealtime(), subject, untilBroken)
        _uiState.update { it.copy(canUndo = history.canUndo, undoStageKey = history.nextSubject) }
    }

    private fun editStage(uiKey: String, group: String? = null, transform: (Stage) -> Stage) = edit(group, subject = uiKey) { state ->
        state.copy(
            stages =
            state.stages.map { editorStage ->
                if (editorStage.uiKey == uiKey) editorStage.copy(stage = transform(editorStage.stage)) else editorStage
            },
        )
    }

    private fun EditorSnapshot.withAssignedIds(): EditorSnapshot = copy(
        stages =
        stages.map { editorStage ->
            val assigned = assignedIds[editorStage.uiKey]
            if (editorStage.stage.id.isNew && assigned != null) editorStage.copy(stage = editorStage.stage.copy(id = assigned)) else editorStage
        },
    )

    private fun newKey(): String = "stage-${nextKey++}"

    companion object {
        /** Matches the property name of `SequenceEditorRoute.sequenceId`. */
        const val ARG_SEQUENCE_ID = "sequenceId"
        const val AUTOSAVE_DEBOUNCE_MS = 500L
        const val WAVE_PREVIEW_MAX_MS = 60_000L
        const val WAVE_PREVIEW_FADE_MS = 120L
        const val WAVE_PREVIEW_TICK_MS = 32L
    }
}
