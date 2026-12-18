package dev.zen.feature.sequences.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.RoundStep
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.WaveModality
import dev.zen.feature.sequences.domain.convertTo
import dev.zen.feature.sequences.domain.playedStages
import dev.zen.feature.sequences.domain.waveConfig
import dev.zen.feature.sequences.domain.withWave
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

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

        override fun setStageWaveEnabled(uiKey: String, enabled: Boolean) = updateStage(uiKey) { it.copy(spec = it.spec.withWave(if (enabled) PranicWaveConfig() else null)) }

        override fun setStageWave(uiKey: String, wave: PranicWaveConfig) = updateStage(uiKey) { it.copy(spec = it.spec.withWave(wave)) }

        override fun setAutoCountFromWave(uiKey: String, enabled: Boolean) = updateStage(uiKey) { stage ->
            val spec = stage.spec
            if (spec is StageSpec.Count) stage.copy(spec = spec.copy(autoCountFromWave = enabled)) else stage
        }

        override fun setPrepDuration(duration: Duration) = Unit

        override fun setStartBellEnabled(enabled: Boolean) = Unit

        override fun setStartBell(bell: Bell) = Unit

        override fun setFinalBell(bell: Bell) = Unit

        override fun setHarmonicProgression(enabled: Boolean) {
            state = state.copy(harmonicProgression = enabled)
        }

        val started = mutableListOf<SadhanaDepth>()

        override fun start(depth: SadhanaDepth) {
            started += depth
        }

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

        var undoCount = 0

        /** What the next Undo restores, as the ViewModel's history would. */
        var undoTarget: SequenceEditorUiState? = null

        override fun undo() {
            undoCount++
            undoTarget?.let { state = it.copy(undoGeneration = state.undoGeneration + 1) }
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

    // Rotating closed the sheet (its target is not saved) while the view model's preview played on.
    @Test
    fun aPlayingPreview_stopsWhenTheBellSheetGoesAway_asOnRotation() {
        val actions = FakeActions(singleStageState())
        val restoration = StateRestorationTester(composeTestRule)
        restoration.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
        composeTestRule.onNodeWithTag("bell_chip_0").performClick()
        composeTestRule.onNodeWithTag("bell_preview").performClick()
        assertThat(actions.state.isBellPreviewPlaying).isTrue()

        restoration.emulateSavedInstanceStateRestore()

        assertThat(actions.stopPreviewCount).isAtLeast(1)
        assertThat(actions.state.isBellPreviewPlaying).isFalse()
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

    // ---- Pranic Wave (K1) ------------------------------------------------------------------

    private fun openSpecSheet(actions: FakeActions) {
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
        composeTestRule.onNodeWithTag("spec_chip_0").performClick()
    }

    @Test
    fun waveSwitch_revealsLabelledSliders() {
        val actions = FakeActions(singleStageState())
        openSpecSheet(actions)

        composeTestRule.onNodeWithTag("wave_switch").performScrollTo().assertIsOff()
        composeTestRule.onNodeWithTag("wave_inhale").assertDoesNotExist()

        composeTestRule.onNodeWithTag("wave_switch").performClick()
        assertThat(actions.state.stages.single().stage.spec.waveConfig).isEqualTo(PranicWaveConfig())
        composeTestRule.onNodeWithTag("wave_switch").assertIsOn()

        // TalkBack hears the phase and its value, not a bare fraction.
        composeTestRule
            .onNodeWithTag("wave_inhale")
            .performScrollTo()
            .assertContentDescriptionEquals("Inhale (rising)")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "10.0 s"))
        composeTestRule
            .onNodeWithTag("wave_crown_hold")
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2.0 s"))
        composeTestRule
            .onNodeWithTag("wave_slowing")
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2.0 %"))
        composeTestRule
            .onNodeWithTag("wave_max_scale")
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1.30×"))
    }

    @Test
    fun wavePresetAndModality_updateTheStage() {
        val actions = FakeActions(singleStageState())
        openSpecSheet(actions)
        composeTestRule.onNodeWithTag("wave_switch").performScrollTo().performClick()

        composeTestRule.onNodeWithTag("wave_preset_DEEP").performScrollTo().performClick()
        val deep = actions.state.stages.single().stage.spec.waveConfig
        assertThat(deep?.inhaleMs).isEqualTo(15_000L)
        assertThat(deep?.rootHoldMs).isEqualTo(2_000L)

        composeTestRule.onNodeWithTag("wave_modality_BOTH").performScrollTo().performClick()
        assertThat(actions.state.stages.single().stage.spec.waveConfig?.modality).isEqualTo(WaveModality.BOTH)
        assertThat(actions.state.stages.single().stage.spec.waveConfig?.inhaleMs).isEqualTo(15_000L)
    }

    @Test
    fun autoCountSwitch_appearsOnlyOnCountStages() {
        val actions = FakeActions(singleStageState())
        openSpecSheet(actions)
        composeTestRule.onNodeWithTag("wave_switch").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("wave_auto_count_switch").assertDoesNotExist()

        composeTestRule.onNodeWithTag("spec_kind_COUNT").performClick()
        // The wave survives the kind change; counting from it starts off.
        assertThat(actions.state.stages.single().stage.spec.waveConfig).isEqualTo(PranicWaveConfig())
        composeTestRule.onNodeWithTag("wave_auto_count_switch").performScrollTo().assertIsOff().performClick()
        assertThat((actions.state.stages.single().stage.spec as StageSpec.Count).autoCountFromWave).isTrue()
        composeTestRule.onNodeWithTag("wave_auto_count_switch").assertIsOn()
    }

    @Test
    fun openHorizonStage_hasNoWaveControls() {
        val actions = FakeActions(singleStageState())
        openSpecSheet(actions)
        composeTestRule.onNodeWithTag("spec_kind_OPEN_HORIZON").performClick()
        composeTestRule.onNodeWithTag("wave_editor").assertDoesNotExist()
    }

    @Test
    fun specChip_marksAStageThatHasAWave() {
        val waved = singleStageState().let { state -> state.copy(stages = state.stages.map { it.copy(stage = it.stage.copy(spec = it.stage.spec.withWave(PranicWaveConfig()))) }) }
        val actions = FakeActions(waved)
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
        composeTestRule.onNodeWithTag("spec_chip_0").assertTextContains("5:00 · Wave")
    }

    // ---- Repeat blocks ---------------------------------------------------------------------

    @Test
    fun repeatEditor_buildsVishuddhiNabhi_threeRoundsWithAFiveSecondBreak() {
        val actions = FakeActions(singleStageState())
        openSpecSheet(actions)

        composeTestRule.onNodeWithTag("spec_kind_ROUNDS").performClick()
        composeTestRule.onNodeWithTag("rounds_editor").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wave_editor").assertDoesNotExist()

        composeTestRule.onNodeWithTag("rounds_step_name_0").performScrollTo().performTextInput("Vishuddhi")
        repeat(4) { composeTestRule.onNodeWithContentDescription("Decrease Vishuddhi length").performScrollTo().performClick() }
        composeTestRule.onNodeWithTag("rounds_add_step").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("rounds_step_name_1").performScrollTo().performTextInput("Nabhi")
        composeTestRule.onNodeWithContentDescription("Increase Break between rounds").performScrollTo().performClick()

        assertThat(actions.state.stages.single().stage.spec)
            .isEqualTo(
                StageSpec.Rounds(
                    steps = listOf(RoundStep("Vishuddhi", 10.seconds), RoundStep("Nabhi", 30.seconds)),
                    rounds = 3,
                    restBetween = 5.seconds,
                ),
            )
        composeTestRule.onNodeWithTag("rounds_total").performScrollTo().assertTextEquals("One round 0:40 · whole block 2:10")
        composeTestRule.onNodeWithTag("rounds_step_remove_0").performScrollTo().performClick()
        assertThat((actions.state.stages.single().stage.spec as StageSpec.Rounds).steps.map { it.name }).containsExactly("Nabhi")
        composeTestRule.onNodeWithTag("rounds_step_remove_0").assertIsNotEnabled()
    }

    private fun roundsSpec() = actions58.state.stages.single().stage.spec as StageSpec.Rounds

    private lateinit var actions58: FakeActions

    // 5 s snapping made 2–4 s steps impossible, and a 20-minute step took 200 taps.
    @Test
    fun repeatEditor_stepLengthsStepFinelyWhenShort_andCoarselyWhenLong() {
        actions58 = FakeActions(stageState(StageSpec.Rounds(listOf(RoundStep("Nabhi", 10.seconds), RoundStep("Kutastha", 55.seconds)), rounds = 3)))
        openSpecSheet(actions58)

        composeTestRule.onNodeWithContentDescription("Decrease Nabhi length").performScrollTo().performClick()
        assertThat(roundsSpec().steps[0].duration).isEqualTo(9.seconds)
        composeTestRule.onNodeWithContentDescription("Increase Kutastha length").performScrollTo().performClick()
        assertThat(roundsSpec().steps[1].duration).isEqualTo(60.seconds)
        composeTestRule.onNodeWithContentDescription("Increase Kutastha length").performClick()
        assertThat(roundsSpec().steps[1].duration).isEqualTo(90.seconds)
    }

    @Test
    fun repeatEditor_offersStepAndBreakPresets_andPreviewsTheStepBell() {
        actions58 = FakeActions(stageState(StageSpec.Rounds(listOf(RoundStep("Nabhi", 10.seconds)), rounds = 3)))
        openSpecSheet(actions58)

        composeTestRule.onNodeWithTag("rounds_step_preset_0_45").performScrollTo().performClick()
        assertThat(roundsSpec().steps[0].duration).isEqualTo(45.seconds)
        composeTestRule.onNodeWithTag("rounds_rest_preset_15").performScrollTo().performClick()
        assertThat(roundsSpec().restBetween).isEqualTo(15.seconds)
        composeTestRule.onNodeWithTag("rounds_step_bell_preview").performScrollTo().performClick()
        assertThat(actions58.previewed).containsExactly(roundsSpec().stepBell)
    }

    @Test
    fun specChip_showsRoundsAndTheWholeBlockLength() {
        val block = StageSpec.Rounds(listOf(RoundStep("Vishuddhi", 10.seconds), RoundStep("Nabhi", 30.seconds)), rounds = 3, restBetween = 5.seconds)
        val actions = FakeActions(stageState(block))
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
        composeTestRule.onNodeWithTag("spec_chip_0").assertTextContains("3× · 2:10")
    }

    // ---- Sadhana Depth Dial & harmonic ladder (K2) -----------------------------------------

    private fun stageState(spec: StageSpec) = singleStageState().let { state -> state.copy(stages = state.stages.map { it.copy(stage = it.stage.copy(spec = spec)) }) }

    // Through the configuration, not LocalDensity: the stage sheet is a window of its own and reads it from there.
    private fun showAtDoubleFont(actions: FakeActions) {
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2f)
    fun atDoubleFontScale_theTopBarStartIsAnIcon_soTheTitleKeepsItsRoom() {
        val actions = FakeActions(stageState(StageSpec.Timed(10.minutes)))
        showAtDoubleFont(actions)

        composeTestRule.onNodeWithTag("editor_start").assert(hasContentDescription("Start")).assert(hasText("Start").not())
        composeTestRule.onNodeWithText("New practice").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_start").performClick()
        composeTestRule.onNodeWithTag("start_depth_sheet").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2f)
    fun atDoubleFontScale_eachDepthCountLabelSitsAboveItsStepper() {
        val actions = FakeActions(stageState(StageSpec.Count(targetCount = 24)))
        showAtDoubleFont(actions)
        composeTestRule.onNodeWithTag("spec_chip_0").performClick()
        composeTestRule.onNodeWithTag("depth_short").performScrollTo()

        val label = composeTestRule.onNode(hasText("Short") and hasAnyAncestor(hasTestTag("depth_short"))).getUnclippedBoundsInRoot()
        val stepper = composeTestRule.onNodeWithContentDescription("Increase Short").getUnclippedBoundsInRoot()
        assertThat(stepper.top).isAtLeast(label.bottom)
    }

    @Test
    fun aRepeatBlockAtTheCap_cannotGrow_andSaysWhy() {
        val big = StageSpec.Rounds(List(8) { RoundStep("s$it", 5.seconds) }, rounds = 108, restBetween = 5.seconds)
        val small = StageSpec.Rounds(listOf(RoundStep("Nabhi", 30.seconds)), rounds = SequenceRules.PLAYED_STAGES_MAX - big.playedStages)
        val state =
            singleStageState().copy(
                stages =
                listOf(
                    EditorStage("stage-0", Stage(StageId.NEW, "", big, Bell("bowl_soft"))),
                    EditorStage("stage-1", Stage(StageId.NEW, "", small, Bell("bowl_soft"))),
                ),
            )
        val actions = FakeActions(state)
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
        composeTestRule.onNodeWithTag("spec_chip_1").performScrollTo().performClick()

        composeTestRule.onNodeWithContentDescription("Increase Rounds").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("rounds_add_step").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithContentDescription("Increase Break between rounds").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("rounds_rest_preset_15").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("rounds_rest_preset_0").performScrollTo().assertIsEnabled()
        composeTestRule.onNodeWithTag("rounds_cap_note").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun stageKindRounds_isDisabledWhenFewerThanDefaultRoundsRemain() {
        val big = StageSpec.Rounds(List(8) { RoundStep("s$it", 5.seconds) }, rounds = 108, restBetween = 5.seconds)
        val filler = StageSpec.Rounds(listOf(RoundStep("r", 5.seconds)), rounds = SequenceRules.PLAYED_STAGES_MAX - big.playedStages - 2)
        val state =
            singleStageState().copy(
                stages =
                listOf(
                    EditorStage("stage-0", Stage(StageId.NEW, "", big, Bell("bowl_soft"))),
                    EditorStage("stage-1", Stage(StageId.NEW, "", filler, Bell("bowl_soft"))),
                    EditorStage("stage-2", Stage(StageId.NEW, "", StageSpec.Timed(5.minutes), Bell("bowl_soft"))),
                ),
            )
        val actions = FakeActions(state)
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
        composeTestRule.onNodeWithTag("editor_list").performScrollToNode(hasTestTag("spec_chip_2"))
        composeTestRule.onNodeWithTag("spec_chip_2").performClick()

        composeTestRule.onNodeWithTag("spec_kind_ROUNDS").assertIsNotEnabled()
    }

    @Test
    fun roundsSpecEditor_showsMutedStreamWarning() {
        val actions = FakeActions(stageState(StageSpec.Rounds(listOf(RoundStep("Nabhi", 10.seconds)), rounds = 3)).copy(mutedOutput = AudioOutput.ALARM))
        openSpecSheet(actions)

        composeTestRule.onNodeWithTag("muted_output_warning").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun editorStart_opensTheDepthSheet_andStartsAtTheChosenDepth() {
        val actions = FakeActions(stageState(StageSpec.Timed(10.minutes)))
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }

        composeTestRule.onNodeWithTag("editor_start").performClick()
        composeTestRule.onNodeWithTag("start_depth_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("depth_DAILY").assertIsSelected()
        composeTestRule.onNodeWithTag("depth_total").assertTextEquals("10 min timed")
        assertThat(actions.started).isEmpty()

        composeTestRule.onNodeWithTag("depth_SHORT").performClick()
        composeTestRule.onNodeWithTag("depth_total").assertTextEquals("6 min 30 s timed")
        composeTestRule.onNodeWithText("10:00 → 6:30").assertIsDisplayed()

        composeTestRule.onNodeWithTag("start_sheet_start").performClick()
        assertThat(actions.started).containsExactly(SadhanaDepth.SHORT)
        composeTestRule.onNodeWithTag("start_depth_sheet").assertDoesNotExist()
    }

    @Test
    fun harmonicSwitch_togglesTheAscendingBowls() {
        val actions = FakeActions(singleStageState())
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }

        composeTestRule.onNodeWithTag("editor_list").performScrollToNode(hasTestTag("editor_settings_toggle"))
        composeTestRule.onNodeWithTag("editor_settings_toggle").performClick()
        composeTestRule.onNodeWithTag("editor_list").performScrollToNode(hasTestTag("editor_harmonic_switch"))
        composeTestRule.onNodeWithTag("editor_harmonic_switch").assertIsOff().performClick()
        assertThat(actions.state.harmonicProgression).isTrue()
        composeTestRule.onNodeWithTag("editor_harmonic_switch").assertIsOn()
    }

    @Test
    fun depthCounts_showAutoTargets_andAcceptCustomOnes() {
        val actions = FakeActions(stageState(StageSpec.Count(targetCount = 24)))
        openSpecSheet(actions)

        composeTestRule.onNodeWithTag("depth_counts_editor").performScrollTo()
        composeTestRule.onNodeWithContentDescription("Short 12").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Deep 48").assertIsDisplayed()
        composeTestRule.onNodeWithTag("depth_short_auto").assertIsSelected()

        composeTestRule.onNodeWithContentDescription("Increase Short").performScrollTo().performClick()
        composeTestRule.onNodeWithContentDescription("Increase Short").performClick()
        assertThat((actions.state.stages.single().stage.spec as StageSpec.Count).shortCount).isEqualTo(14)
        composeTestRule.onNodeWithContentDescription("Short 14").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Decrease Deep").performScrollTo().performClick()
        assertThat((actions.state.stages.single().stage.spec as StageSpec.Count).deepCount).isEqualTo(47)

        composeTestRule.onNodeWithTag("depth_short_auto").performScrollTo().performClick()
        assertThat((actions.state.stages.single().stage.spec as StageSpec.Count).shortCount).isNull()
    }

    @Test
    fun depthCounts_areHiddenForShortRitualCounts() {
        val actions = FakeActions(stageState(StageSpec.Count(targetCount = 3, milestoneEvery = 0)))
        openSpecSheet(actions)
        composeTestRule.onNodeWithTag("count_editor").assertIsDisplayed()
        composeTestRule.onNodeWithTag("depth_counts_editor").assertDoesNotExist()
    }

    @Test
    fun undo_isDisabledWithNothingToUndo_andOfferedInTheTopBarAndTheStageSheet() {
        val actions = FakeActions(singleStageState())
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
        composeTestRule.onNodeWithTag("editor_undo").assertIsNotEnabled()

        actions.state = actions.state.copy(canUndo = true, undoStageKey = "stage-0")
        composeTestRule.onNodeWithTag("editor_undo").assertIsEnabled().performClick()
        assertThat(actions.undoCount).isEqualTo(1)

        composeTestRule.onNodeWithTag("spec_chip_0").performClick()
        composeTestRule.onNodeWithTag("spec_undo").performScrollTo().assertIsEnabled().performClick()
        assertThat(actions.undoCount).isEqualTo(2)
    }

    @Test
    fun theStageSheetsUndo_isOffWhenTheNextUndoWouldChangeSomethingElse() {
        val actions = FakeActions(singleStageState().copy(canUndo = true, undoStageKey = null))
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }

        composeTestRule.onNodeWithTag("editor_undo").assertIsEnabled()
        composeTestRule.onNodeWithTag("spec_chip_0").performClick()
        composeTestRule.onNodeWithTag("spec_undo").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun undo_putsTheSequenceNameBackInItsField_andTypingBuildsOnIt() {
        val before = singleStageState().copy(canUndo = true)
        val actions = FakeActions(before)
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
        composeTestRule.onNodeWithTag("editor_name").performTextReplacement("Dusk")
        actions.undoTarget = before

        composeTestRule.onNodeWithTag("editor_undo").performClick()

        composeTestRule.onNodeWithTag("editor_name").assertTextContains("Dawn")
        composeTestRule.onNodeWithTag("editor_name").performTextInputSelection(TextRange(4))
        composeTestRule.onNodeWithTag("editor_name").performTextInput("!")
        assertThat(actions.state.name).isEqualTo("Dawn!")
    }

    @Test
    fun undo_putsAStageNameBackInItsField_andTypingBuildsOnIt() {
        val before = singleStageState().let { state ->
            state.copy(canUndo = true, stages = state.stages.map { it.copy(stage = it.stage.copy(name = "Sit")) })
        }
        val actions = FakeActions(before)
        composeTestRule.setContent {
            ZenTheme { SequenceEditorScreen(uiState = actions.state, actions = actions, onBack = {}) }
        }
        composeTestRule.onNodeWithTag("stage_name_0").performTextReplacement("Breath")
        actions.undoTarget = before

        composeTestRule.onNodeWithTag("editor_undo").performClick()

        composeTestRule.onNodeWithTag("stage_name_0").assertTextContains("Sit")
        composeTestRule.onNodeWithTag("stage_name_0").performTextInputSelection(TextRange(3))
        composeTestRule.onNodeWithTag("stage_name_0").performTextInput("!")
        assertThat(actions.state.stages.single().stage.name).isEqualTo("Sit!")
    }
}
