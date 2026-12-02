package dev.zen.feature.sequences.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.BellCue
import dev.zen.core.common.AudioOutput
import dev.zen.core.datastore.toBellPlayback
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.sequences.data.SequenceTemplates
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.RoundStep
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.StageKind
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.WaveModality
import dev.zen.feature.sequences.domain.waveConfig
import dev.zen.feature.sequences.testing.FakeSequenceRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class SequenceEditorViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val repository = FakeSequenceRepository()
    private val settings = FakeSettingsRepository()
    private val bellPlayer = FakeBellPlayer()
    private val clock = FakeClock()
    private val store = ViewModelStore()

    @After
    fun tearDown() {
        store.clear()
    }

    private fun createViewModel(
        id: Long = 0L,
        applicationScope: CoroutineScope,
        handle: SavedStateHandle = SavedStateHandle(mapOf(SequenceEditorViewModel.ARG_SEQUENCE_ID to id)),
    ): SequenceEditorViewModel {
        val factory =
            viewModelFactory {
                initializer {
                    SequenceEditorViewModel(
                        savedStateHandle = handle,
                        repository = repository,
                        settingsRepository = settings,
                        bellPlayer = bellPlayer,
                        applicationScope = applicationScope,
                        clock = clock,
                    )
                }
            }
        return ViewModelProvider.create(store, factory)[SequenceEditorViewModel::class]
    }

    private fun TestScope.loadedDraft(): SequenceEditorViewModel {
        val viewModel = createViewModel(applicationScope = backgroundScope)
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun newDraft_isNotWrittenUntilFirstEdit() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()

        advanceTimeBy(10.seconds)
        assertThat(repository.saved).isEmpty()
        assertThat(viewModel.uiState.value.isUnsavedDraft).isTrue()
        assertThat(viewModel.uiState.value.stages).hasSize(1)
        assertThat(viewModel.uiState.value.finalBell).isEqualTo(Bell("gong_temple", strikes = 3))

        viewModel.setName("Dawn")
        advanceUntilIdle()

        assertThat(repository.saved).hasSize(1)
        assertThat(viewModel.uiState.value.isUnsavedDraft).isFalse()
    }

    @Test
    fun autosave_waitsFor500msDebounceAndCoalescesEdits() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()

        viewModel.setName("D")
        advanceTimeBy(300)
        viewModel.setName("Da")
        advanceTimeBy(300)
        viewModel.setName("Dawn")
        advanceTimeBy(499)
        runCurrent()
        assertThat(repository.saved).isEmpty()

        advanceTimeBy(2)
        runCurrent()
        assertThat(repository.saved.map { it.name }).containsExactly("Dawn")
    }

    @Test
    fun editsMadeDuringSlowSave_areKeptAndSavedNext() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val gate = CompletableDeferred<Unit>()
        repository.saveGate = gate

        viewModel.setName("A")
        advanceTimeBy(501)
        runCurrent()
        assertThat(repository.saved).hasSize(1)

        viewModel.setName("AB")
        viewModel.addStage()
        gate.complete(Unit)
        runCurrent()

        val afterFirstSave = viewModel.uiState.value
        assertThat(afterFirstSave.name).isEqualTo("AB")
        assertThat(afterFirstSave.stages).hasSize(2)
        assertThat(afterFirstSave.stages[0].stage.id.isNew).isFalse()

        advanceUntilIdle()
        assertThat(repository.saved.map { it.name }).containsExactly("A", "AB").inOrder()
        assertThat(repository.saved[1].id).isEqualTo(afterFirstSave.sequenceId)
        assertThat(repository.saved[1].stages[0].id).isEqualTo(afterFirstSave.stages[0].stage.id)
        assertThat(repository.count()).isEqualTo(1)
    }

    @Test
    fun stageIds_stayStableAcrossAutosaves() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        viewModel.addStage()
        advanceUntilIdle()
        val ids = viewModel.uiState.value.stages.map { it.stage.id }

        val keys = viewModel.uiState.value.stages.map { it.uiKey }
        viewModel.moveStage(keys[1], keys[0])
        viewModel.setStageName(keys[0], "Hong-Sau")
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.stages.map { it.stage.id }).containsExactly(ids[1], ids[0]).inOrder()
        assertThat(repository.sequences.single().stages.map { it.id }).containsExactly(ids[1], ids[0]).inOrder()
        assertThat(repository.sequences.single().stages[1].name).isEqualTo("Hong-Sau")
    }

    @Test
    fun deletingTheOnlyStage_isBlocked() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val onlyKey = viewModel.uiState.value.stages.single().uiKey

        viewModel.removeStage(onlyKey)
        assertThat(viewModel.uiState.value.stages).hasSize(1)
        assertThat(viewModel.uiState.value.revision).isEqualTo(0L)

        viewModel.addStage()
        viewModel.removeStage(onlyKey)
        assertThat(viewModel.uiState.value.stages.map { it.uiKey }).doesNotContain(onlyKey)
        assertThat(viewModel.uiState.value.canDeleteStage).isFalse()
    }

    @Test
    fun lastTimedStageBell_editsFinalBell() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        viewModel.addStage()
        val keys = viewModel.uiState.value.stages.map { it.uiKey }
        val gong = Bell("gong_temple", strikes = 2, vibrate = true)
        val chime = Bell("chime_wood")

        viewModel.setStageBell(keys[1], gong)
        viewModel.setStageBell(keys[0], chime)

        val state = viewModel.uiState.value
        assertThat(state.finalBell).isEqualTo(gong)
        assertThat(state.stages[1].stage.endBell).isNotEqualTo(gong)
        assertThat(state.stages[0].stage.endBell).isEqualTo(chime)
        assertThat(state.bellForStage(1)).isEqualTo(gong)
    }

    // Bowing out of a last Paravastha rings the final bell (SessionTimeline), so its chip must edit that bell.
    @Test
    fun lastOpenHorizonStageBell_editsTheFinalBellThatRings() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val key = viewModel.uiState.value.stages.single().uiKey
        viewModel.setStageKind(key, StageKind.OPEN_HORIZON)
        val tingsha = Bell("bell_tingsha")

        viewModel.setStageBell(key, tingsha)

        val state = viewModel.uiState.value
        assertThat(state.isFinalBellStage(0)).isTrue()
        assertThat(state.finalBell).isEqualTo(tingsha)
        assertThat(state.bellForStage(0)).isEqualTo(tingsha)
        assertThat(state.stages.single().stage.endBell).isNotEqualTo(tingsha)
    }

    @Test
    fun anOpenHorizonStageBeforeTheEnd_keepsItsOwnBell() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val first = viewModel.uiState.value.stages.single().uiKey
        viewModel.setStageKind(first, StageKind.OPEN_HORIZON)
        viewModel.addStage()
        val tingsha = Bell("bell_tingsha")

        viewModel.setStageBell(first, tingsha)

        val state = viewModel.uiState.value
        assertThat(state.isFinalBellStage(0)).isFalse()
        assertThat(state.stages[0].stage.endBell).isEqualTo(tingsha)
        assertThat(state.finalBell).isNotEqualTo(tingsha)
    }

    @Test
    fun switchingKind_convertsSpec() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val key = viewModel.uiState.value.stages.single().uiKey

        viewModel.setStageKind(key, StageKind.COUNT)

        assertThat(viewModel.uiState.value.stages.single().stage.spec).isEqualTo(StageSpec.Count(targetCount = 24))
    }

    @Test
    fun start_persistsUntouchedDraftAndRequestsNavigation() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()

        viewModel.start(SadhanaDepth.DEEP)
        advanceUntilIdle()

        val pending = viewModel.uiState.value.pendingStart
        assertThat(pending?.depth).isEqualTo(SadhanaDepth.DEEP)
        assertThat(pending?.sequenceId?.isNew).isFalse()
        assertThat(repository.count()).isEqualTo(1)

        viewModel.onStartHandled()
        assertThat(viewModel.uiState.value.pendingStart).isNull()
    }

    @Test
    fun harmonicProgression_isLoadedAndAutosaved() = runTest(mainDispatcherRule.testDispatcher) {
        val saved = repository.save(SequenceTemplates.kriyaSadhana().copy(harmonicProgression = false))
        val viewModel = createViewModel(id = saved.id.value, applicationScope = backgroundScope)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.harmonicProgression).isFalse()

        viewModel.setHarmonicProgression(true)
        advanceUntilIdle()

        assertThat(repository.getSequence(saved.id)?.harmonicProgression).isTrue()
    }

    @Test
    fun existingSequence_loadsOnceAndSavesInPlace() = runTest(mainDispatcherRule.testDispatcher) {
        val saved = repository.save(SequenceTemplates.kriyaSadhana())
        repository.saved.clear()
        val viewModel = createViewModel(id = saved.id.value, applicationScope = backgroundScope)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.toSequence(PersistedMeta()).stages).isEqualTo(saved.stages)
        assertThat(repository.saved).isEmpty()

        viewModel.setName("Kriya — long")
        advanceUntilIdle()
        assertThat(repository.saved.single().id).isEqualTo(saved.id)
        assertThat(repository.saved.single().sortOrder).isEqualTo(saved.sortOrder)
        assertThat(repository.count()).isEqualTo(1)
    }

    @Test
    fun missingSequence_showsNotFoundAndIgnoresEdits() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = createViewModel(id = 99L, applicationScope = backgroundScope)
        advanceUntilIdle()

        viewModel.setName("x")
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.notFound).isTrue()
        assertThat(repository.saved).isEmpty()
        assertThat(viewModel.uiState.value.sequenceId).isEqualTo(SequenceId.NEW)
    }

    @Test
    fun clearingWithPendingEdit_flushesOnApplicationScope() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        viewModel.setName("Unsaved")
        advanceTimeBy(100)

        store.clear()
        // The flush runs on the application scope (backgroundScope here), which advanceUntilIdle skips.
        runCurrent()

        assertThat(repository.saved.map { it.name }).containsExactly("Unsaved")
    }

    @Test
    fun previewBell_ringsConfiguredCueWithCurrentSettings_andTracksPlayback() = runTest(mainDispatcherRule.testDispatcher) {
        settings.setBellVolumePct(35f)
        settings.setAudioOutput(AudioOutput.MEDIA)
        val viewModel = loadedDraft()
        val bell = Bell("gong_temple", strikes = 3, vibrate = true, earsSealed = true)

        viewModel.previewBell(bell)
        advanceUntilIdle()

        assertThat(bellPlayer.played).containsExactly(
            BellCue("gong_temple", strikes = 3, vibrate = true, earsSealed = true) to settings.current.toBellPlayback(),
        )
        assertThat(bellPlayer.played.single().second.volumePct).isEqualTo(35f)
        assertThat(viewModel.uiState.value.isBellPreviewPlaying).isTrue()

        bellPlayer.finishAll()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isBellPreviewPlaying).isFalse()
        // Previewing is not an edit: nothing is written for a draft.
        assertThat(repository.saved).isEmpty()
    }

    @Test
    fun stopBellPreview_cancelsOnlyThePreview() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        viewModel.previewBell(Bell("bowl_soft"))
        advanceUntilIdle()

        viewModel.stopBellPreview()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.isBellPreviewPlaying).isFalse()
        assertThat(bellPlayer.isPlaying.value).isFalse()
    }

    @Test
    fun stopBellPreview_beforeSettingsResolve_preventsPlaybackFromStarting() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        viewModel.previewBell(Bell("bowl_soft"))
        viewModel.stopBellPreview()
        advanceUntilIdle()

        assertThat(bellPlayer.played).isEmpty()
        assertThat(viewModel.uiState.value.isBellPreviewPlaying).isFalse()
        assertThat(bellPlayer.isPlaying.value).isFalse()
    }

    @Test
    fun mutedOutput_followsSelectedStream() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        assertThat(viewModel.uiState.value.mutedOutput).isNull()

        bellPlayer.mutedOutputs.value = setOf(AudioOutput.MEDIA)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.mutedOutput).isNull()

        settings.setAudioOutput(AudioOutput.MEDIA)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.mutedOutput).isEqualTo(AudioOutput.MEDIA)
    }

    // ---- Pranic Wave (K1) ------------------------------------------------------------------

    @Test
    fun waveSwitch_addsDefaultWave_andRestoresEditedSettingsWhenTurnedBackOn() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val key = viewModel.uiState.value.stages.single().uiKey

        viewModel.setStageWaveEnabled(key, true)
        assertThat(viewModel.uiState.value.stages.single().stage.spec.waveConfig).isEqualTo(PranicWaveConfig())

        viewModel.setStageWave(key, PranicWaveConfig(inhaleMs = 6_000L, modality = WaveModality.HAPTIC))
        viewModel.setStageWaveEnabled(key, false)
        assertThat(viewModel.uiState.value.stages.single().stage.spec.waveConfig).isNull()

        viewModel.setStageWaveEnabled(key, true)
        assertThat(viewModel.uiState.value.stages.single().stage.spec.waveConfig)
            .isEqualTo(PranicWaveConfig(inhaleMs = 6_000L, modality = WaveModality.HAPTIC))
    }

    @Test
    fun setStageWave_clampsIntoRange_andIsIgnoredWhileTheWaveIsOff() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val key = viewModel.uiState.value.stages.single().uiKey

        viewModel.setStageWave(key, PranicWaveConfig(inhaleMs = 6_000L))
        assertThat(viewModel.uiState.value.revision).isEqualTo(0L)
        assertThat(viewModel.uiState.value.stages.single().stage.spec.waveConfig).isNull()

        viewModel.setStageWaveEnabled(key, true)
        viewModel.setStageWave(key, PranicWaveConfig(inhaleMs = 90_000L, maxScaleFactor = 3f, lengtheningPctPerSixCycles = 12f))
        val wave = viewModel.uiState.value.stages.single().stage.spec.waveConfig
        assertThat(wave?.inhaleMs).isEqualTo(30_000L)
        assertThat(wave?.maxScaleFactor).isEqualTo(1.30f)
        assertThat(wave?.lengtheningPctPerSixCycles).isEqualTo(5f)
    }

    @Test
    fun autoCountFromWave_onlyAppliesToCountStagesWithAWave() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val key = viewModel.uiState.value.stages.single().uiKey

        viewModel.setStageWaveEnabled(key, true)
        viewModel.setAutoCountFromWave(key, true)
        assertThat(viewModel.uiState.value.stages.single().stage.spec).isInstanceOf(StageSpec.Timed::class.java)

        viewModel.setStageKind(key, StageKind.COUNT)
        viewModel.setAutoCountFromWave(key, true)
        val count = viewModel.uiState.value.stages.single().stage.spec as StageSpec.Count
        assertThat(count.wave).isEqualTo(PranicWaveConfig())
        assertThat(count.autoCountFromWave).isTrue()

        // Switching the wave off also turns counting from it off.
        viewModel.setStageWaveEnabled(key, false)
        assertThat((viewModel.uiState.value.stages.single().stage.spec as StageSpec.Count).autoCountFromWave).isFalse()
    }

    @Test
    fun openHorizonStage_ignoresWaveEdits() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val key = viewModel.uiState.value.stages.single().uiKey
        viewModel.setStageKind(key, StageKind.OPEN_HORIZON)
        val revision = viewModel.uiState.value.revision

        viewModel.setStageWaveEnabled(key, true)
        viewModel.setAutoCountFromWave(key, true)
        assertThat(viewModel.uiState.value.revision).isEqualTo(revision)
        assertThat(viewModel.uiState.value.stages.single().stage.spec.waveConfig).isNull()
    }

    @Test
    fun waveEdits_areAutosaved() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val key = viewModel.uiState.value.stages.single().uiKey
        viewModel.setStageKind(key, StageKind.COUNT)
        viewModel.setStageWaveEnabled(key, true)
        viewModel.setAutoCountFromWave(key, true)
        advanceUntilIdle()

        val saved = repository.saved.last().stages.single().spec as StageSpec.Count
        assertThat(saved.wave).isEqualTo(PranicWaveConfig())
        assertThat(saved.autoCountFromWave).isTrue()
    }

    @Test
    fun undo_isOffUntilTheFirstEdit_andWalksBackOneStepAtATime() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        assertThat(viewModel.uiState.value.canUndo).isFalse()

        viewModel.setName("Dawn")
        clock.advanceByMillis(5_000L)
        viewModel.addStage()
        assertThat(viewModel.uiState.value.canUndo).isTrue()

        viewModel.undo()
        assertThat(viewModel.uiState.value.stages).hasSize(1)
        assertThat(viewModel.uiState.value.name).isEqualTo("Dawn")
        viewModel.undo()
        assertThat(viewModel.uiState.value.name).isEmpty()
        assertThat(viewModel.uiState.value.canUndo).isFalse()

        viewModel.undo() // nothing left: no change, no extra revision
        assertThat(viewModel.uiState.value.name).isEmpty()
    }

    @Test
    fun undo_takesBackAWholeBurstOfTyping() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        listOf("K", "Kr", "Kri", "Kriya").forEach {
            viewModel.setName(it)
            clock.advanceByMillis(300L)
        }

        viewModel.undo()
        assertThat(viewModel.uiState.value.name).isEmpty()
        assertThat(viewModel.uiState.value.canUndo).isFalse()
    }

    @Test
    fun undo_alone_asksTheNameFieldsToReload() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        viewModel.setName("Dawn")
        assertThat(viewModel.uiState.value.undoGeneration).isEqualTo(0)

        viewModel.undo()
        assertThat(viewModel.uiState.value.undoGeneration).isEqualTo(1)

        viewModel.undo() // nothing left to take back
        assertThat(viewModel.uiState.value.undoGeneration).isEqualTo(1)
    }

    @Test
    fun undo_restoresADeletedStageWithItsId_andAutosavesTheRestoredSequence() = runTest(mainDispatcherRule.testDispatcher) {
        val saved = repository.save(SequenceTemplates.kriyaSadhana())
        val viewModel = createViewModel(id = saved.id.value, applicationScope = backgroundScope)
        advanceUntilIdle()
        val pranayama = viewModel.uiState.value.stages.first { it.stage.name == "Kriya Pranayama" }

        viewModel.removeStage(pranayama.uiKey)
        advanceUntilIdle()
        assertThat(repository.sequences.single().stages.map { it.name }).doesNotContain("Kriya Pranayama")

        viewModel.undo()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.stages.map { it.stage }).isEqualTo(saved.stages)
        assertThat(repository.sequences.single().stages).isEqualTo(saved.stages)
    }

    @Test
    fun undo_keepsIdsAssignedBySavesAfterTheSnapshot() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        viewModel.setName("Dawn")
        viewModel.addStage() // snapshot taken here still holds the first stage's unsaved id
        advanceUntilIdle()
        val firstId = viewModel.uiState.value.stages.first().stage.id
        assertThat(firstId.isNew).isFalse()

        viewModel.undo()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.stages.single().stage.id).isEqualTo(firstId)
        assertThat(repository.sequences.single().stages.single().id).isEqualTo(firstId)
        assertThat(repository.count()).isEqualTo(1)
    }

    // After process death the editor came back as a blank new sequence, and its next save made a second one.
    @Test
    fun aNewSequenceRemembersItsIdAcrossProcessDeath_andIsNotSavedTwice() = runTest(mainDispatcherRule.testDispatcher) {
        val handle = SavedStateHandle(mapOf(SequenceEditorViewModel.ARG_SEQUENCE_ID to 0L))
        val viewModel = createViewModel(applicationScope = backgroundScope, handle = handle)
        advanceUntilIdle()
        viewModel.setName("Evening")
        advanceUntilIdle()
        val saved = repository.sequences.single()
        assertThat(handle.get<Long>(SequenceEditorViewModel.ARG_SEQUENCE_ID)).isEqualTo(saved.id.value)

        // The process dies; the saved state comes back without the old view model.
        store.clear()
        val restoredHandle = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        val restored = createViewModel(applicationScope = backgroundScope, handle = restoredHandle)
        advanceUntilIdle()
        assertThat(restored.uiState.value.name).isEqualTo("Evening")
        restored.setName("Evening sit")
        advanceUntilIdle()

        assertThat(repository.sequences.map { it.name }).containsExactly("Evening sit")
    }

    // A drag across five slots made five Undo steps.
    @Test
    fun aDragAcrossSeveralSlots_undoesAsOneMove_evenWithPausesOnTheWay() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        repeat(3) { viewModel.addStage() }
        val keys = viewModel.uiState.value.stages.map { it.uiKey }
        clock.advanceByMillis(5_000L)

        viewModel.dragStage(keys[0], keys[1])
        clock.advanceByMillis(2_000L)
        viewModel.dragStage(keys[0], keys[2])
        clock.advanceByMillis(2_000L)
        viewModel.dragStage(keys[0], keys[3])
        viewModel.endStageDrag()
        assertThat(viewModel.uiState.value.stages.map { it.uiKey }).containsExactly(keys[1], keys[2], keys[3], keys[0]).inOrder()

        viewModel.undo()
        assertThat(viewModel.uiState.value.stages.map { it.uiKey }).containsExactly(*keys.toTypedArray()).inOrder()
    }

    @Test
    fun theTalkBackMoveActions_areAStepEach() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        repeat(2) { viewModel.addStage() }
        val keys = viewModel.uiState.value.stages.map { it.uiKey }
        clock.advanceByMillis(5_000L)

        viewModel.moveStage(keys[0], keys[1])
        viewModel.moveStage(keys[0], keys[2])
        viewModel.undo()

        assertThat(viewModel.uiState.value.stages.map { it.uiKey }).containsExactly(keys[1], keys[0], keys[2]).inOrder()
    }

    // One group for the whole spec sheet merged unrelated edits made within a second into one Undo.
    @Test
    fun differentFieldsOfAStageSpec_undoSeparately_whileABurstOnOneFieldIsOneStep() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val key = viewModel.uiState.value.stages.single().uiKey
        viewModel.setStageKind(key, StageKind.COUNT)
        clock.advanceByMillis(5_000L)

        viewModel.setStageSpec(key, StageSpec.Count(targetCount = 25))
        viewModel.setStageSpec(key, StageSpec.Count(targetCount = 26))
        viewModel.setStageSpec(key, StageSpec.Count(targetCount = 26, milestoneEvery = 6))

        viewModel.undo()
        assertThat(viewModel.uiState.value.stages.single().stage.spec).isEqualTo(StageSpec.Count(targetCount = 26))
        viewModel.undo()
        assertThat(viewModel.uiState.value.stages.single().stage.spec).isEqualTo(StageSpec.Count(targetCount = 24))
    }

    @Test
    fun addingAndRemovingARepeatStep_areStepsOfTheirOwn() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val key = viewModel.uiState.value.stages.single().uiKey
        viewModel.setStageKind(key, StageKind.ROUNDS)
        val start = viewModel.uiState.value.stages.single().stage.spec as StageSpec.Rounds
        clock.advanceByMillis(5_000L)

        val added = start.copy(steps = start.steps + RoundStep("Nabhi", 30.seconds))
        viewModel.setStageSpec(key, added)
        viewModel.setStageSpec(key, added.copy(steps = added.steps.drop(1)))
        viewModel.undo()

        assertThat(viewModel.uiState.value.stages.single().stage.spec).isEqualTo(added)
    }

    // The stage sheet's Undo reached into whatever was edited last, even another stage.
    @Test
    fun undoStageKey_namesTheStageTheNextUndoChanges() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        viewModel.addStage()
        val keys = viewModel.uiState.value.stages.map { it.uiKey }
        clock.advanceByMillis(5_000L)

        viewModel.setStageSpec(keys[0], StageSpec.Timed(7.minutes))
        assertThat(viewModel.uiState.value.undoStageKey).isEqualTo(keys[0])
        viewModel.setStageName(keys[1], "Hong-Sau")
        assertThat(viewModel.uiState.value.undoStageKey).isEqualTo(keys[1])
        viewModel.setName("Dusk")
        assertThat(viewModel.uiState.value.undoStageKey).isNull()
        viewModel.undo()
        assertThat(viewModel.uiState.value.undoStageKey).isEqualTo(keys[1])
    }

    @Test
    fun anEditThatWouldPlayMoreThanTheCap_isRefused_andNoStageCanBeAddedAtTheCap() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = loadedDraft()
        val first = viewModel.uiState.value.stages.single().uiKey
        viewModel.setStageKind(first, StageKind.ROUNDS)
        val big = StageSpec.Rounds(List(8) { RoundStep("s$it", 5.seconds) }, rounds = 108, restBetween = 5.seconds)
        viewModel.setStageSpec(first, big)
        assertThat(viewModel.uiState.value.stages.single().stage.spec).isEqualTo(big)

        viewModel.addStage()
        val second = viewModel.uiState.value.stages.last().uiKey
        viewModel.setStageKind(second, StageKind.ROUNDS)
        val before = viewModel.uiState.value.stages.last().stage.spec
        viewModel.setStageSpec(second, big)

        assertThat(viewModel.uiState.value.stages.last().stage.spec).isEqualTo(before)
        assertThat(viewModel.uiState.value.playedStages).isAtMost(SequenceRules.PLAYED_STAGES_MAX)
    }
}
