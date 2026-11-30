package dev.zen.feature.sequences.ui.editor

import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import kotlin.time.Duration

/** Editor intents; implemented by [SequenceEditorViewModel] and by fakes in UI tests. */
interface SequenceEditorActions {
    fun setName(name: String)

    fun addStage()

    fun removeStage(uiKey: String)

    fun moveStage(fromKey: String, toKey: String)

    fun setStageName(uiKey: String, name: String)

    fun setStageSpec(uiKey: String, spec: StageSpec)

    fun setStageKind(uiKey: String, kind: StageKind)

    fun setStageBell(uiKey: String, bell: Bell)

    fun setPrepDuration(duration: Duration)

    fun setStartBellEnabled(enabled: Boolean)

    fun setStartBell(bell: Bell)

    fun setFinalBell(bell: Bell)

    /** Rings [bell] as configured (sound, strikes, vibrate, Jyoti swell), replacing any running preview. */
    fun previewBell(bell: Bell)

    fun stopBellPreview()

    fun start()
}
