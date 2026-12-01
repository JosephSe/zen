package dev.zen.feature.sequences.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.BellPlayer
import dev.zen.core.common.AudioOutput
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.designsystem.component.StageStripSegment
import dev.zen.core.designsystem.component.StageVisualKind
import dev.zen.feature.sequences.data.SequenceRepository
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceSummary
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.estimatedDuration
import dev.zen.feature.sequences.domain.summary
import dev.zen.feature.sequences.session.SessionController
import dev.zen.feature.sequences.ui.mutedBellOutput
import dev.zen.feature.sequences.ui.start.DepthPreview
import dev.zen.feature.sequences.ui.start.depthPreviews
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SequenceCardUi(
    val id: SequenceId,
    val name: String,
    val summary: SequenceSummary,
    val segments: List<StageStripSegment>,
    /** Short · Daily · Deep previews for the Start sheet. */
    val depthPreviews: List<DepthPreview> = emptyList(),
)

data class SequencesListUiState(
    val isLoading: Boolean = true,
    val cards: List<SequenceCardUi> = emptyList(),
    /** The sequence just deleted; non-null while its Undo snackbar should show. */
    val recentlyDeleted: DeletedSequence? = null,
    /** The bells' stream is at volume 0, so a sit started now would be silent. */
    val mutedOutput: AudioOutput? = null,
    /** A sit is under way (a new one would be refused); the list offers the way back to it. */
    val sitRunning: Boolean = false,
)

/** Keyed by [id], so a second sequence of the same name gets a snackbar of its own. */
data class DeletedSequence(
    val id: Long,
    val name: String,
)

@HiltViewModel
class SequencesListViewModel
@Inject
constructor(
    private val repository: SequenceRepository,
    settingsRepository: SettingsRepository,
    bellPlayer: BellPlayer,
    sessions: SessionController,
) : ViewModel() {
    private val recentlyDeleted = MutableStateFlow<MeditationSequence?>(null)

    val uiState: StateFlow<SequencesListUiState> =
        combine(
            repository.observeSequences(),
            recentlyDeleted,
            mutedBellOutput(settingsRepository, bellPlayer).onStart { emit(null) },
            sessions.session.map { it?.runtime?.isFinished == false },
        ) { sequences, deleted, muted, running ->
            SequencesListUiState(
                isLoading = false,
                cards = sequences.map { it.toCard() },
                recentlyDeleted = deleted?.let { DeletedSequence(it.id.value, it.name) },
                mutedOutput = muted,
                sitRunning = running,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SequencesListUiState(),
        )

    fun duplicate(id: SequenceId, copySuffix: String) {
        viewModelScope.launch { repository.duplicate(id, copySuffix) }
    }

    fun rename(id: SequenceId, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.rename(id, name) }
    }

    fun delete(id: SequenceId) {
        viewModelScope.launch {
            val snapshot = repository.delete(id) ?: return@launch
            recentlyDeleted.value = snapshot
        }
    }

    /** Undo from the snackbar shown for [id]; a snackbar for an earlier delete does nothing. */
    fun undoDelete(id: Long) {
        val snapshot = recentlyDeleted.value?.takeIf { it.id.value == id } ?: return
        recentlyDeleted.value = null
        viewModelScope.launch { repository.restore(snapshot) }
    }

    /** The snackbar shown for [id] went away; a late one for an earlier delete leaves the newer Undo. */
    fun onUndoDismissed(id: Long) {
        recentlyDeleted.update { current -> current?.takeUnless { it.id.value == id } }
    }

    /** Leaving the list cancels its snackbar, so its Undo is given up rather than replayed on return. */
    fun onLeave() {
        recentlyDeleted.value = null
    }
}

internal fun MeditationSequence.toCard(): SequenceCardUi = SequenceCardUi(
    id = id,
    name = name,
    summary = summary(),
    segments =
    stages.mapIndexed { index, stage ->
        StageStripSegment(
            id = "${id.value}-$index",
            // Open stages with no minimum still get a sliver so they stay visible.
            weight = stage.spec.estimatedDuration().inWholeSeconds.toFloat().coerceAtLeast(30f),
            kind =
            when (stage.spec.kind) {
                StageKind.TIMED, StageKind.ROUNDS -> StageVisualKind.TIMED
                StageKind.COUNT -> StageVisualKind.COUNT
                StageKind.OPEN_HORIZON -> StageVisualKind.OPEN_HORIZON
            },
            label = stage.name,
        )
    },
    depthPreviews = depthPreviews(),
)
