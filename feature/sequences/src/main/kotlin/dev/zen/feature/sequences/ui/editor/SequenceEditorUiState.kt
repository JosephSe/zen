package dev.zen.feature.sequences.ui.editor

import dev.zen.core.common.AudioOutput
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.SequenceSummary
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.playedStages
import dev.zen.feature.sequences.domain.summarize
import java.time.Instant
import kotlin.time.Duration

/** A stage in the editor buffer. [uiKey] is stable for the editor's lifetime, even before a [Stage.id] exists. */
data class EditorStage(
    val uiKey: String,
    val stage: Stage,
)

data class SequenceEditorUiState(
    val isLoading: Boolean = true,
    val notFound: Boolean = false,
    val sequenceId: SequenceId = SequenceId.NEW,
    val name: String = "",
    val stages: List<EditorStage> = emptyList(),
    val prepDuration: Duration = Duration.ZERO,
    val startBell: Bell? = null,
    val finalBell: Bell = Bell(soundId = "gong_temple", strikes = 3),
    /** Stage openings step up the pitched bowl ladder (plan 0003 §2.2). */
    val harmonicProgression: Boolean = false,
    val bridgeChoice: String? = null,
    /** Sound used for new stages and for turning the start bell on. */
    val defaultStageBell: Bell = Bell(soundId = "bowl_soft"),
    /** Incremented on every user edit; autosave persists when it is ahead of the saved revision. */
    val revision: Long = 0L,
    /** Set after Start persisted the sequence; the screen navigates and calls `onStartHandled()`. */
    val pendingStart: PendingStart? = null,
    /** Transient audio status; never part of the saved buffer. */
    val isBellPreviewPlaying: Boolean = false,
    /** Transient Wave Sculptor audition playhead in ms from phase origin; `null` when silent. */
    val wavePreviewElapsedMs: Long? = null,
    /** The selected system stream is at volume 0 (muted-stream warning). */
    val mutedOutput: AudioOutput? = null,
    /** There is an earlier version of the buffer to go back to. */
    val canUndo: Boolean = false,
    /** The stage the next Undo changes; `null` when it changes anything else (the stage sheet's Undo is off then). */
    val undoStageKey: String? = null,
    /** Bumped by every Undo: a text field holding its own copy of a name reloads it from the buffer. */
    val undoGeneration: Int = 0,
) {
    val isEditable: Boolean get() = !isLoading && !notFound
    val isUnsavedDraft: Boolean get() = sequenceId.isNew

    /** Stages a sit of this sequence plays, Repeat blocks unrolled; at most [SequenceRules.PLAYED_STAGES_MAX]. */
    val playedStages: Int get() = stages.sumOf { it.stage.spec.playedStages }
    val canAddStage: Boolean get() = stages.size < SequenceRules.MAX_STAGES && playedStages < SequenceRules.PLAYED_STAGES_MAX

    /** How many stages the stage [uiKey] may unroll into without the sit going over the cap. */
    fun playedStagesAllowedFor(uiKey: String): Int = SequenceRules.PLAYED_STAGES_MAX - (playedStages - (stages.firstOrNull { it.uiKey == uiKey }?.stage?.spec?.playedStages ?: 0))
    val canDeleteStage: Boolean get() = stages.size > SequenceRules.MIN_STAGES
    val summary: SequenceSummary get() = summarize(stages.map { it.stage.spec })

    /**
     * Last Stage Bell Rule (plan §4.4): the last stage's bell chip edits [finalBell], since that is
     * what rings when it ends, whatever its kind (a last Paravastha included: bowing out rings it).
     */
    fun isFinalBellStage(index: Int): Boolean = index == stages.lastIndex

    fun bellForStage(index: Int): Bell = if (isFinalBellStage(index)) finalBell else stages[index].stage.endBell

    internal fun snapshot(): EditorSnapshot = EditorSnapshot(name, stages, prepDuration, startBell, finalBell, harmonicProgression, bridgeChoice)

    internal fun restoring(snapshot: EditorSnapshot): SequenceEditorUiState = copy(
        name = snapshot.name,
        stages = snapshot.stages,
        prepDuration = snapshot.prepDuration,
        startBell = snapshot.startBell,
        finalBell = snapshot.finalBell,
        harmonicProgression = snapshot.harmonicProgression,
        bridgeChoice = snapshot.bridgeChoice,
    )

    internal fun toSequence(meta: PersistedMeta): MeditationSequence = MeditationSequence(
        id = sequenceId,
        name = name,
        stages = stages.map { it.stage },
        prepDuration = prepDuration,
        startBell = startBell,
        finalBell = finalBell,
        sortOrder = meta.sortOrder,
        createdAt = meta.createdAt,
        updatedAt = meta.createdAt,
        harmonicProgression = harmonicProgression,
        bridgeChoice = bridgeChoice,
    )
}

/** A Start the editor persisted and now hands to the host, at the depth chosen on the Start sheet. */
data class PendingStart(
    val sequenceId: SequenceId,
    val depth: SadhanaDepth,
    val arrival: ArrivalPreludePlan? = null,
)

/** The user-editable part of the buffer: what Undo restores. */
internal data class EditorSnapshot(
    val name: String,
    val stages: List<EditorStage>,
    val prepDuration: Duration,
    val startBell: Bell?,
    val finalBell: Bell,
    val harmonicProgression: Boolean,
    val bridgeChoice: String?,
)

/** Fields the repository owns; carried through saves but never edited in the UI. */
internal data class PersistedMeta(
    val sortOrder: Int = 0,
    val createdAt: Instant = Instant.EPOCH,
)
