package dev.zen.feature.sequences.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.RoundStep
import dev.zen.feature.sequences.domain.RoundsExpander
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.convertTo
import dev.zen.feature.sequences.domain.withWave
import dev.zen.feature.sequences.testing.SessionFixtures.plan
import dev.zen.feature.sequences.ui.session.SessionScreenModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class EditorDepthAndWaveSculptorTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private class RecordingActions(initial: SequenceEditorUiState) : SequenceEditorActions {
        var state by mutableStateOf(initial)
        val started = mutableListOf<SadhanaDepth>()
        var wavePreviewStarts = 0
        var wavePreviewStops = 0

        override fun setName(name: String) {
            state = state.copy(name = name)
        }

        override fun addStage() = Unit

        override fun removeStage(uiKey: String) = Unit

        override fun moveStage(fromKey: String, toKey: String) = Unit

        override fun setStageName(uiKey: String, name: String) = Unit

        override fun setStageSpec(uiKey: String, spec: StageSpec) = Unit

        override fun setStageKind(uiKey: String, kind: StageKind) {
            state = state.copy(stages = state.stages.map { if (it.uiKey == uiKey) it.copy(stage = it.stage.copy(spec = it.stage.spec.convertTo(kind))) else it })
        }

        override fun setStageBell(uiKey: String, bell: Bell) = Unit

        override fun setStageWaveEnabled(uiKey: String, enabled: Boolean) {
            state = state.copy(stages = state.stages.map { if (it.uiKey == uiKey) it.copy(stage = it.stage.copy(spec = it.stage.spec.withWave(if (enabled) PranicWaveConfig() else null))) else it })
        }

        override fun setStageWave(uiKey: String, wave: PranicWaveConfig) {
            state = state.copy(stages = state.stages.map { if (it.uiKey == uiKey) it.copy(stage = it.stage.copy(spec = it.stage.spec.withWave(wave))) else it })
        }

        override fun setAutoCountFromWave(uiKey: String, enabled: Boolean) = Unit

        override fun setPrepDuration(duration: Duration) = Unit

        override fun setStartBellEnabled(enabled: Boolean) = Unit

        override fun setStartBell(bell: Bell) = Unit

        override fun setFinalBell(bell: Bell) = Unit

        override fun setHarmonicProgression(enabled: Boolean) = Unit

        override fun previewBell(bell: Bell) = Unit

        override fun stopBellPreview() = Unit

        override fun previewWaveCycle(wave: PranicWaveConfig) {
            wavePreviewStarts++
            state = state.copy(wavePreviewElapsedMs = 0L)
        }

        override fun stopWavePreview() {
            wavePreviewStops++
            state = state.copy(wavePreviewElapsedMs = null)
        }

        override fun undo() = Unit

        override fun start(depth: SadhanaDepth) {
            started += depth
        }
    }

    @Test
    fun editorDepthPreview_showsModeBannerAndBeginsAtDeepWithoutMutatingSavedStages() {
        val initial =
            SequenceEditorUiState(
                isLoading = false,
                name = "Kriya",
                stages =
                listOf(
                    EditorStage("s1", Stage(StageId(1), "Prepare", StageSpec.Timed(10.minutes), Bell(soundId = "bowl_soft"))),
                    EditorStage("s2", Stage(StageId(2), "Breath", StageSpec.Count(targetCount = 24), Bell(soundId = "bowl_soft"))),
                    EditorStage(
                        "s3",
                        Stage(
                            StageId(3),
                            "Rounds",
                            StageSpec.Rounds(steps = listOf(RoundStep("Nabhi", 30.seconds)), rounds = 3),
                            Bell(soundId = "bowl_soft"),
                        ),
                    ),
                ),
            )
        val actions = RecordingActions(initial)

        composeTestRule.setContent {
            ZenTheme {
                SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {})
            }
        }

        composeTestRule.onNodeWithTag("editor_mode_banner").assertTextContains("Editing saved practice")
        composeTestRule.onNodeWithTag("editor_list").performScrollToNode(hasTestTag("editor_depth_preview_bar"))
        composeTestRule.onNodeWithTag("editor_preview_depth_DEEP").performClick()
        composeTestRule.onNodeWithTag("editor_begin_with_preview").performClick()

        assertThat(actions.started).containsExactly(SadhanaDepth.DEEP)
        // Saved stages remain untouched!
        assertThat((actions.state.stages[0].stage.spec as StageSpec.Timed).duration).isEqualTo(10.minutes)
        assertThat((actions.state.stages[1].stage.spec as StageSpec.Count).targetCount).isEqualTo(24)
    }

    @Test
    fun waveSculptor_neverAutoPlaysOnOpen_andTogglesEvolutionGhostTrace() {
        val initial =
            SequenceEditorUiState(
                isLoading = false,
                name = "Wave test",
                stages =
                listOf(
                    EditorStage("s1", Stage(StageId(1), "Spinal", StageSpec.Timed(10.minutes, wave = PranicWaveConfig()), Bell(soundId = "bowl_soft"))),
                ),
            )
        val actions = RecordingActions(initial)

        composeTestRule.setContent {
            ZenTheme {
                SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {})
            }
        }

        composeTestRule.onNodeWithTag("spec_chip_0").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertThat(actions.wavePreviewStarts).isEqualTo(0)
        composeTestRule.onNodeWithTag("stage_sheet_mode_banner").assertTextContains("Editing saved practice")
        composeTestRule.onNodeWithTag("wave_sculptor_canvas").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("wave_evolution_ghost_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("wave_evolution_ghost_note").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sessionScreenModel_parsesRepeatLinesAndComputesMonotonicWaveElevation() {
        val expanded =
            RoundsExpander.expand(
                Stage(
                    StageId(1),
                    "Kriya",
                    StageSpec.Rounds(
                        steps = listOf(RoundStep("Vishuddhi", 10.seconds), RoundStep("Nabhi", 30.seconds)),
                        rounds = 3,
                        restBetween = 5.seconds,
                    ),
                    Bell(soundId = "bowl_soft"),
                ),
            )
        val repeatPlan = plan(*expanded.toTypedArray())
        val runtimeAtStep2 = SessionTimeline.start(repeatPlan, 0L, 0L).runtime
        val model1 = SessionScreenModel.from(runtimeAtStep2, 0L)
        assertThat(model1.repeatStepName).isEqualTo("Vishuddhi")
        assertThat(model1.repeatRoundLabel).isEqualTo("Round 1 of 3")

        val waveStage = Stage(StageId(2), "Breath", StageSpec.Timed(10.minutes, wave = PranicWaveConfig(inhaleMs = 8_000L, crownHoldMs = 2_000L, exhaleMs = 8_000L, rootHoldMs = 0L)), Bell(soundId = "bowl_soft"))
        val waveRuntime = SessionTimeline.start(plan(waveStage), 0L, 0L).runtime
        val atStart = SessionScreenModel.from(waveRuntime, 0L)
        val atCrown = SessionScreenModel.from(waveRuntime, 8_500L)
        assertThat(atStart.waveElevation).isWithin(0.01f).of(0f)
        assertThat(atCrown.waveElevation).isWithin(0.01f).of(1f)
    }
}
