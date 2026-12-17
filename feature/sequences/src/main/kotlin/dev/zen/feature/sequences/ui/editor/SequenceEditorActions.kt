package dev.zen.feature.sequences.ui.editor

import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import kotlin.time.Duration

/** Editor intents; implemented by [SequenceEditorViewModel] and by fakes in UI tests. */
interface SequenceEditorActions {
    fun setName(name: String)

    fun addStage()

    fun removeStage(uiKey: String)

    /** One discrete move (the TalkBack move actions): a step of Undo of its own. */
    fun moveStage(fromKey: String, toKey: String)

    /** One slot of a drag; the whole drag, until [endStageDrag], is one step of Undo. */
    fun dragStage(fromKey: String, toKey: String) = moveStage(fromKey, toKey)

    fun endStageDrag() = Unit

    fun setStageName(uiKey: String, name: String)

    fun setStageSpec(uiKey: String, spec: StageSpec)

    fun setStageKind(uiKey: String, kind: StageKind)

    fun setStageBell(uiKey: String, bell: Bell)

    /** Turns a Timed/Count stage's Pranic Wave on (restoring the last settings) or off. */
    fun setStageWaveEnabled(uiKey: String, enabled: Boolean)

    /** Replaces the settings of a stage's (already enabled) Pranic Wave. */
    fun setStageWave(uiKey: String, wave: PranicWaveConfig)

    /** Count stages with a wave only: count one bead per completed wave cycle. */
    fun setAutoCountFromWave(uiKey: String, enabled: Boolean)

    fun setPrepDuration(duration: Duration)

    fun setStartBellEnabled(enabled: Boolean)

    fun setStartBell(bell: Bell)

    fun setFinalBell(bell: Bell)

    /** Ascending harmonic stage bowls (plan 0003 §2.2). */
    fun setHarmonicProgression(enabled: Boolean)

    fun setBridge(choice: String?) = Unit

    /** Rings [bell] as configured (sound, strikes, vibrate, Jyoti swell), replacing any running preview. */
    fun previewBell(bell: Bell)

    fun stopBellPreview()

    /** Plays up to one cycle (capped at 60 s) of [wave] from phase origin (plan 0004 §3.5, U2.3). */
    fun previewWaveCycle(wave: PranicWaveConfig) = Unit

    /** Stops any running wave preview with a smooth 120 ms fade. */
    fun stopWavePreview() = Unit

    /** Goes back one editing step (a burst of typing or dragging counts as one); autosaved like any edit. */
    fun undo()

    /** Persists the sequence, then asks the host to start it at [depth]. */
    fun start(depth: SadhanaDepth)

    fun startWithArrival(depth: SadhanaDepth, arrival: ArrivalPreludePlan) = start(depth)
}
