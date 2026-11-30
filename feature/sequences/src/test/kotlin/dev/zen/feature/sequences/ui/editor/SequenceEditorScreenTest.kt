package dev.zen.feature.sequences.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.convertTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class)
class SequenceEditorScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    /** Minimal stateful stand-in for the ViewModel. */
    private class FakeActions(initial: SequenceEditorUiState) : SequenceEditorActions {
        var state by mutableStateOf(initial)

        private fun updateStage(uiKey: String, transform: (Stage) -> Stage) {
            state = state.copy(stages = state.stages.map { if (it.uiKey == uiKey) it.copy(stage = transform(it.stage)) else it })
        }

        override fun setName(name: String) {
            state = state.copy(name = name)
        }

        override fun addStage() = Unit

        override fun removeStage(uiKey: String) = Unit

        override fun moveStage(fromKey: String, toKey: String) = Unit

        override fun setStageName(uiKey: String, name: String) = updateStage(uiKey) { it.copy(name = name) }

        override fun setStageSpec(uiKey: String, spec: StageSpec) = updateStage(uiKey) { it.copy(spec = spec) }

        override fun setStageKind(uiKey: String, kind: StageKind) = updateStage(uiKey) { it.copy(spec = it.spec.convertTo(kind)) }

        override fun setStageBell(uiKey: String, bell: Bell) = Unit

        override fun setPrepDuration(duration: Duration) = Unit

        override fun setStartBellEnabled(enabled: Boolean) = Unit

        override fun setStartBell(bell: Bell) = Unit

        override fun setFinalBell(bell: Bell) = Unit

        override fun start() = Unit

        val previewed = mutableListOf<Bell>()
        var stopPreviewCount = 0

        override fun previewBell(bell: Bell) {
            previewed += bell
            state = state.copy(isBellPreviewPlaying = true)
        }

        override fun stopBellPreview() {
            stopPreviewCount++
            state = state.copy(isBellPreviewPlaying = false)
        }
    }

    private fun singleStageState() = SequenceEditorUiState(
        isLoading = false,
        name = "Dawn",
        stages = listOf(EditorStage("stage-0", Stage(StageId.NEW, "", StageSpec.Timed(5.minutes), Bell("bowl_soft")))),
    )

    @Test
    fun switchingSpecKind_swapsTheEditorAndConvertsTheStage() {
        val actions = FakeActions(singleStageState())
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }

        composeTestRule.onNodeWithTag("spec_chip_0").performClick()
        composeTestRule.onNodeWithTag("timed_editor").assertIsDisplayed()

        composeTestRule.onNodeWithTag("spec_kind_COUNT").performClick()
        composeTestRule.onNodeWithTag("count_editor").assertIsDisplayed()
        assertThat(actions.state.stages.single().stage.spec).isEqualTo(StageSpec.Count(targetCount = 24))

        composeTestRule.onNodeWithTag("spec_kind_OPEN_HORIZON").performClick()
        composeTestRule.onNodeWithTag("open_editor").assertIsDisplayed()
        assertThat(actions.state.stages.single().stage.spec.kind).isEqualTo(StageKind.OPEN_HORIZON)
    }

    @Test
    fun onlyStage_cannotBeDeleted() {
        val actions = FakeActions(singleStageState())
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }

        composeTestRule.onNodeWithTag("stage_delete_0").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("editor_summary").assertIsDisplayed()
    }

    @Test
    fun bellSheet_previewsConfiguredBell_andStopsOnSecondTap() {
        val actions = FakeActions(singleStageState())
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }

        composeTestRule.onNodeWithTag("bell_chip_0").performClick()
        composeTestRule.onNodeWithTag("bell_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bell_preview").performClick()
        assertThat(actions.previewed).containsExactly(actions.state.finalBell)

        composeTestRule.onNodeWithTag("bell_preview").assertTextContains("Stop preview")
        composeTestRule.onNodeWithTag("bell_preview").performClick()
        assertThat(actions.stopPreviewCount).isEqualTo(1)
    }

    @Test
    fun bellSheet_selectingSoundAuditionsASingleStrike() {
        val actions = FakeActions(singleStageState())
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }

        composeTestRule.onNodeWithTag("bell_chip_0").performClick()
        composeTestRule.onNodeWithText("Tingsha").performClick()
        assertThat(actions.previewed).containsExactly(Bell("bell_tingsha"))
    }

    @Test
    fun bellSheet_showsMutedStreamWarning() {
        val actions = FakeActions(singleStageState().copy(mutedOutput = AudioOutput.ALARM))
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }

        composeTestRule.onNodeWithTag("bell_chip_0").performClick()
        composeTestRule.onNodeWithTag("muted_output_warning").assertIsDisplayed()
    }
}
