package dev.zen.feature.sequences.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.BellCatalog
import dev.zen.core.audio.BellPlayer
import dev.zen.core.common.AudioOutput
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.designsystem.component.StageStripSegment
import dev.zen.core.designsystem.component.StageVisualKind
import dev.zen.feature.sequences.data.SequenceRepository
import dev.zen.feature.sequences.domain.HarmonicProgression
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceSummary
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.estimatedDuration
import dev.zen.feature.sequences.domain.formatClock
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

data class StagePreviewUi(
    val index: Int,
    val name: String,
    val kind: StageKind,
    val detailLine: String,
    val subNote: String,
    val frequencyBadge: String,
    val roleTag: String,
    val weightFraction: Float,
    val hasWave: Boolean,
)

data class SequenceCardUi(
    val id: SequenceId,
    val name: String,
    val summary: SequenceSummary,
    val segments: List<StageStripSegment>,
    /** Short · Daily · Deep previews for the Start sheet & inline Transmission Scale. */
    val depthPreviews: List<DepthPreview> = emptyList(),
    val harmonicProgression: Boolean = false,
    val hasWaveStage: Boolean = false,
    val hasAutoCountCapableStage: Boolean = false,
    val autoCountFromWaveEnabled: Boolean = false,
    val waveSample: PranicWaveConfig? = null,
    val stagesByDepth: Map<SadhanaDepth, List<StagePreviewUi>> = emptyMap(),
    val totalBreathsByDepth: Map<SadhanaDepth, Int> = emptyMap(),
    val practice: MeditationSequence? = null,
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

    fun toggleHarmonicProgression(id: SequenceId, enabled: Boolean) {
        viewModelScope.launch {
            val current = repository.getSequence(id) ?: return@launch
            if (current.harmonicProgression == enabled) return@launch
            repository.save(current.copy(harmonicProgression = enabled))
        }
    }

    fun toggleAutoCountFromWave(id: SequenceId, enabled: Boolean) {
        viewModelScope.launch {
            val current = repository.getSequence(id) ?: return@launch
            val updatedStages =
                current.stages.map { stage ->
                    val spec = stage.spec
                    if (spec is StageSpec.Count && spec.wave != null) {
                        stage.copy(spec = spec.copy(autoCountFromWave = enabled))
                    } else {
                        stage
                    }
                }
            repository.save(current.copy(stages = updatedStages))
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

private val LADDER_NOTES =
    listOf(
        "C3 · 130.8Hz" to "BOWL C3",
        "E♭3 · 155.6Hz" to "BOWL E♭3",
        "G3 · 196.0Hz" to "BOWL G3",
        "B♭3 · 233.1Hz" to "BOWL B♭3",
    )

internal fun MeditationSequence.toCard(): SequenceCardUi {
    val firstWave =
        stages.firstNotNullOfOrNull { stage ->
            when (val spec = stage.spec) {
                is StageSpec.Timed -> spec.wave
                is StageSpec.Count -> spec.wave
                else -> null
            }
        }
    val autoCountStages = stages.mapNotNull { (it.spec as? StageSpec.Count)?.takeIf { c -> c.wave != null } }

    val stagesByDepth =
        SadhanaDepth.entries.associateWith { depth ->
            // What a sit really plays: the ladder rewrites bowls, and the last stage closes with the final bell.
            val scaled = SadhanaScaler.scale(this, depth)
            val played = HarmonicProgression.apply(scaled)
            val weights = scaled.stages.map { it.spec.estimatedDuration().inWholeSeconds.toFloat().coerceAtLeast(30f) }
            val maxWeight = weights.maxOrNull()?.coerceAtLeast(1f) ?: 1f
            played.stages.mapIndexed { idx, stage ->
                val isLast = idx == played.stages.lastIndex
                val closingBell = if (isLast) played.finalBell else stage.endBell
                val opensWithLadder = harmonicProgression && (idx > 0 || played.startBell != null)
                val spec = stage.spec
                val wave =
                    when (spec) {
                        is StageSpec.Timed -> spec.wave
                        is StageSpec.Count -> spec.wave
                        else -> null
                    }
                val ladderPair = LADDER_NOTES[idx.coerceAtMost(LADDER_NOTES.lastIndex)]
                val freqBadge =
                    when {
                        wave != null -> "144→216Hz"
                        opensWithLadder -> ladderPair.first
                        else -> BellCatalog.displayName(closingBell.soundId)
                    }
                val roleTag =
                    when {
                        spec is StageSpec.OpenHorizon -> "STILLNESS VOID"
                        spec is StageSpec.Rounds -> "ROUNDS ×${spec.rounds}"
                        wave != null && spec is StageSpec.Count -> "KRIYA AXIS"
                        opensWithLadder -> ladderPair.second
                        spec is StageSpec.Count -> "MALA COUNT"
                        else -> "TIMED ARC"
                    }
                val detailLine =
                    when (spec) {
                        is StageSpec.Timed -> {
                            val strikes = if (closingBell.strikes > 1) " · ${closingBell.strikes} Strikes" else ""
                            "Timed: ${formatClock(spec.duration)}$strikes"
                        }

                        is StageSpec.Count -> {
                            val mode = if (spec.autoCountFromWave && spec.wave != null) "Wave Auto-Count" else "Vol-Down / Tap"
                            "Count: ${spec.targetCount} Breaths · $mode"
                        }

                        is StageSpec.OpenHorizon -> "Min ${formatClock(spec.minimumDuration)} → Open count up"

                        is StageSpec.Rounds -> "Repeat: ${spec.rounds}× (${spec.steps.size} steps · ${formatClock(spec.totalDuration)})"
                    }
                val subNote =
                    when {
                        closingBell.earsSealed -> "Jyoti-safe haptic swell active"

                        spec is StageSpec.OpenHorizon -> "Runs until physical bow-out hold"

                        wave != null ->
                            "Spinal wave glide (${wave.inhaleMs / 1000}·${wave.crownHoldMs / 1000}·${wave.exhaleMs / 1000}·${wave.rootHoldMs / 1000}s)"

                        spec is StageSpec.Count -> "Blind screen tap & Volume-Down enabled"

                        spec is StageSpec.Rounds -> spec.steps.joinToString(" → ") { it.name.ifBlank { "Step" } }

                        else -> "${BellCatalog.displayName(closingBell.soundId)} ${if (isLast) "final bell" else "at stage transition"}"
                    }
                StagePreviewUi(
                    index = idx,
                    name = stage.name.ifBlank { "Stage ${idx + 1}" },
                    kind = spec.kind,
                    detailLine = detailLine,
                    subNote = subNote,
                    frequencyBadge = freqBadge,
                    roleTag = roleTag,
                    weightFraction = (weights[idx] / maxWeight).coerceIn(0.14f, 1f),
                    hasWave = wave != null,
                )
            }
        }

    val totalBreathsByDepth =
        SadhanaDepth.entries.associateWith { depth ->
            SadhanaScaler.scale(this, depth).stages.sumOf { (it.spec as? StageSpec.Count)?.targetCount ?: 0 }
        }

    return SequenceCardUi(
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
        practice = this,
        harmonicProgression = harmonicProgression,
        hasWaveStage = firstWave != null,
        hasAutoCountCapableStage = autoCountStages.isNotEmpty(),
        autoCountFromWaveEnabled = autoCountStages.any { it.autoCountFromWave },
        waveSample = firstWave,
        stagesByDepth = stagesByDepth,
        totalBreathsByDepth = totalBreathsByDepth,
    )
}
