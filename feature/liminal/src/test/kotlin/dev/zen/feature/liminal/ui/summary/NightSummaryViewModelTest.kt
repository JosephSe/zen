package dev.zen.feature.liminal.ui.summary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.ThemeMode
import dev.zen.core.datastore.RecallDraftStore
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.core.testing.MainDispatcherRule
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightTag
import dev.zen.feature.liminal.domain.RecallStatus
import dev.zen.feature.liminal.domain.RemHitRate
import dev.zen.feature.liminal.domain.SleepStage
import dev.zen.feature.liminal.domain.SleepStageInterval
import dev.zen.feature.liminal.testing.FakeAcousticProfileRepository
import dev.zen.feature.liminal.testing.FakeLiminalController
import dev.zen.feature.liminal.testing.FakeNightHistoryRepository
import dev.zen.feature.liminal.testing.FakeSleepStageSource
import dev.zen.feature.liminal.testing.FakeVoiceMemoPlayer
import dev.zen.feature.liminal.testing.NightFixtures.MIN
import dev.zen.feature.liminal.testing.NightFixtures.WALL0
import dev.zen.feature.liminal.testing.NightFixtures.bookmark
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NightSummaryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val clock = FakeClock(initialElapsedRealtimeMs = 1_000_000L, initialWallTimeMillis = WALL0)
    private val controller = FakeLiminalController(clock)
    private val profiles = FakeAcousticProfileRepository(listOf(AcousticProfile(id = 1L, name = "Next to Pillow (Quiet)", whisperFloorDb = -36f, cueBoostDb = 2f)))
    private val older = record(id = 1L, startedWall = WALL0 - 86_400_000L)
    private val lucid = record(id = 2L, events = listOf(chime(300, -34f), chime(301, -32.5f, pulse = 1), bookmark(304)))
    private val memoA = "night_1_2.m4a"
    private val memoB = "night_1_3.m4a"
    private val recalled =
        record(
            id = 3L,
            startedWall = WALL0 - 2 * 86_400_000L,
            events = listOf(bookmark(100).copy(audioMemo = memoA, rowId = 1L), bookmark(200), bookmark(100).copy(audioMemo = memoB, rowId = 3L)),
        )
    private val history = FakeNightHistoryRepository(listOf(lucid, older, recalled))
    private val player = FakeVoiceMemoPlayer(mapOf(memoA to 42_000L, memoB to 9_000L))
    private val sleep = FakeSleepStageSource()

    private fun TestScope.viewModel(
        sessionId: Long = 0L,
        drafts: RecallDraftStore = RecallDraftStore.None,
        settings: SettingsRepository? = null,
    ): NightSummaryViewModel {
        val vm =
            NightSummaryViewModel(
                savedStateHandle = SavedStateHandle(mapOf(NightSummaryViewModel.ARG_SESSION_ID to sessionId)),
                controller = controller,
                history = history,
                profiles = profiles,
                appScope = backgroundScope,
                player = player,
                io = mainDispatcherRule.testDispatcher,
                sleep = sleep,
                drafts = drafts,
                settings = settings,
            )
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    /** A completed recall keeps the existing note-to-Room path. */
    private fun complete(id: Long) {
        history.nights.value =
            history.nights.value.map { night ->
                if (night.id == id) night.copy(recallStatus = RecallStatus.COMPLETE) else night
            }
    }

    @Test
    fun byId_loadsThatNightWithItsSweetSpotAndProfile() = runTest(mainDispatcherRule.testDispatcher) {
        val state = viewModel(1L).uiState.value
        assertThat(state.loading).isFalse()
        assertThat(state.record?.id).isEqualTo(1L)
        assertThat(state.sweetSpots).isEmpty()
    }

    @Test
    fun withoutAFinishedNight_showsTheNewest() = runTest(mainDispatcherRule.testDispatcher) {
        val state = viewModel().uiState.value
        assertThat(state.record?.id).isEqualTo(2L)
        assertThat(state.sweetSpots.single().cue).isEqualTo(chime(301, -32.5f, pulse = 1))
        assertThat(state.profile?.id).isEqualTo(1L)
    }

    @Test
    fun justFinishedNight_waitsForItsRowInsteadOfShowingAnOlderNight() = runTest(mainDispatcherRule.testDispatcher) {
        val config = LiminalConfig(profile = AcousticProfile(id = 1L, name = "Next to Pillow (Quiet)"))
        val startedWall = WALL0 + 999L
        controller.set(LiminalTimeline.end(LiminalTimeline.start(config, 0L, startedWall), 10L))

        val vm = viewModel()
        assertThat(vm.uiState.value.loading).isTrue()

        history.add(record(id = 3L, startedWall = startedWall))
        runCurrent()
        assertThat(vm.uiState.value.loading).isFalse()
        assertThat(vm.uiState.value.record?.id).isEqualTo(3L)

        vm.dismiss()
        assertThat(controller.night.value).isNull()
    }

    @Test
    fun adopt_setsTheProfileBoostSoItsDefaultChimeIsThatLevel() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel()
        val spot = vm.uiState.value.sweetSpots.single()
        vm.adopt(spot)
        runCurrent()
        assertThat(profiles.get(1L).cueBoostDb).isEqualTo(3.5f)
        assertThat(profiles.get(1L).cueLevelDb).isEqualTo(-32.5f)
        assertThat(vm.uiState.value.adoptedCues).containsExactly(spot.cue.atWall)
    }

    @Test
    fun adopt_isUnavailableWhenTheProfileNoLongerExists() = runTest(mainDispatcherRule.testDispatcher) {
        history.add(record(id = 4L, profileName = "Gone", events = listOf(chime(300), bookmark(301))))
        val vm = viewModel(4L)
        assertThat(vm.uiState.value.profile).isNull()
        vm.adopt(vm.uiState.value.sweetSpots.single())
        runCurrent()
        assertThat(profiles.get(1L).cueBoostDb).isEqualTo(2f)
    }

    @Test
    fun tagsSaveAtOnceAndTheNoteAfterAPause() = runTest(mainDispatcherRule.testDispatcher) {
        complete(2L)
        val vm = viewModel(2L)
        vm.onTagToggled(NightTag.VIBRATIONS)
        runCurrent()
        assertThat(history.journalSaves.last()).isEqualTo(Triple(2L, "", setOf(NightTag.VIBRATIONS)))

        vm.onNoteChange("Rolled out")
        runCurrent()
        assertThat(vm.uiState.value.noteInput).isEqualTo("Rolled out")
        assertThat(history.journalSaves).hasSize(1)
        advanceTimeBy(NightSummaryViewModel.NOTE_SAVE_DELAY_MS + 1)
        assertThat(history.journalSaves.last()).isEqualTo(Triple(2L, "Rolled out", setOf(NightTag.VIBRATIONS)))

        vm.onTagToggled(NightTag.VIBRATIONS)
        runCurrent()
        assertThat(history.journalSaves.last()).isEqualTo(Triple(2L, "Rolled out", emptySet<NightTag>()))
    }

    // A tag toggled inside the note's 500 ms pause was overwritten when the note saved with the old tags.
    @Test
    fun aTagToggledWhileTheNoteWaits_survivesTheNoteSave() = runTest(mainDispatcherRule.testDispatcher) {
        complete(2L)
        history.saveLatencyMs = 200L
        val vm = viewModel(2L)
        vm.onNoteChange("Rolled out")
        advanceTimeBy(400L)
        vm.onTagToggled(NightTag.VIBRATIONS)
        // Saves run on the app scope (backgroundScope here), which advanceUntilIdle does not wait for.
        advanceTimeBy(2_000L)

        val saved = history.nights.value.single { it.id == 2L }
        assertThat(saved.tags).containsExactly(NightTag.VIBRATIONS)
        assertThat(saved.notes).isEqualTo("Rolled out")
        assertThat(vm.uiState.value.record?.tags).containsExactly(NightTag.VIBRATIONS)
    }

    @Test
    fun twoQuickTagToggles_bothStick() = runTest(mainDispatcherRule.testDispatcher) {
        history.saveLatencyMs = 200L
        val vm = viewModel(2L)
        vm.onTagToggled(NightTag.VIBRATIONS)
        vm.onTagToggled(NightTag.LUCID_DREAM)
        runCurrent()
        assertThat(vm.uiState.value.record?.tags).containsExactly(NightTag.VIBRATIONS, NightTag.LUCID_DREAM)
        advanceTimeBy(2_000L)

        assertThat(history.nights.value.single { it.id == 2L }.tags).containsExactly(NightTag.VIBRATIONS, NightTag.LUCID_DREAM)
    }

    @Test
    fun rapidTagToggleBack_beforeSaveFinishes_persistsTheRevert() = runTest(mainDispatcherRule.testDispatcher) {
        history.saveLatencyMs = 200L
        val vm = viewModel(2L)

        vm.onTagToggled(NightTag.VIBRATIONS)
        advanceTimeBy(50L)
        vm.onTagToggled(NightTag.VIBRATIONS)
        advanceTimeBy(1_000L)

        assertThat(history.nights.value.single { it.id == 2L }.tags).isEmpty()
    }

    @Test
    fun noteRevertedRightBeforeClosing_stillSavesTheEmptyNote() = runTest(mainDispatcherRule.testDispatcher) {
        complete(2L)
        history.saveLatencyMs = 200L
        val vm = viewModel(2L)
        val store = ViewModelStore().apply { put("summary", vm) }

        vm.onNoteChange("Draft")
        advanceTimeBy(NightSummaryViewModel.NOTE_SAVE_DELAY_MS + 10L)
        // Save #1 is now in flight; revert the note and close the screen before Room re-emits.
        vm.onNoteChange("")
        store.clear()
        advanceTimeBy(1_000L)

        assertThat(history.nights.value.single { it.id == 2L }.notes).isEmpty()
    }

    @Test
    fun unknownRecall_keepsTheNoteAsADraftUntilSave() = runTest(mainDispatcherRule.testDispatcher) {
        val drafts = MemoryDrafts()
        val vm = viewModel(2L, drafts)
        vm.onNoteChange("A doorway")
        runCurrent()
        assertThat(history.journalSaves).isEmpty()
        assertThat(history.nights.value.single { it.id == 2L }.notes).isEmpty()

        advanceTimeBy(NightSummaryViewModel.NOTE_SAVE_DELAY_MS + 1)
        assertThat(drafts.texts.value[2L]).isEqualTo("A doorway")
        assertThat(history.recallSaves).isEmpty()

        vm.saveRecall()
        runCurrent()
        assertThat(history.recallSaves.last()).isEqualTo(Triple(2L, "A doorway", RecallStatus.COMPLETE))
        assertThat(history.nights.value.single { it.id == 2L }.recallStatus).isEqualTo(RecallStatus.COMPLETE)
        assertThat(drafts.texts.value[2L]).isEmpty()
        assertThat(drafts.clearedPrompts).containsExactly(2L)
    }

    @Test
    fun completedRecall_showsCommittedNotesRatherThanAnOlderDraft() = runTest(mainDispatcherRule.testDispatcher) {
        val drafts = MemoryDrafts()
        drafts.texts.value = mapOf(2L to "older draft")
        history.nights.value =
            history.nights.value.map { night ->
                if (night.id == 2L) night.copy(notes = "committed", recallStatus = RecallStatus.COMPLETE) else night
            }
        val vm = viewModel(2L, drafts)
        assertThat(vm.uiState.value.noteInput).isEqualTo("committed")
    }

    @Test
    fun later_keepsCommittedNotesAndDoesNotReplaceThemWithTheDraft() = runTest(mainDispatcherRule.testDispatcher) {
        val drafts = MemoryDrafts()
        history.nights.value =
            history.nights.value.map { night ->
                if (night.id == 2L) night.copy(notes = "already written") else night
            }
        val vm = viewModel(2L, drafts)
        vm.onNoteChange("not yet")
        vm.deferRecall()
        runCurrent()

        val saved = history.nights.value.single { it.id == 2L }
        assertThat(saved.notes).isEqualTo("already written")
        assertThat(saved.recallStatus).isEqualTo(RecallStatus.LATER)
        assertThat(drafts.texts.value[2L]).isEqualTo("not yet")
        assertThat(drafts.clearedPrompts).containsExactly(2L)
        assertThat(history.journalSaves).isEmpty()

        vm.saveRecall()
        runCurrent()
        val completed = history.nights.value.single { it.id == 2L }
        assertThat(completed.notes).isEqualTo("not yet")
        assertThat(completed.recallStatus).isEqualTo(RecallStatus.COMPLETE)
    }

    @Test
    fun wearable_twoOriginsWithoutAChoice_doesNotScoreASplicedHitRate() = runTest(mainDispatcherRule.testDispatcher) {
        val night = history.nights.value.single { it.id == 2L }
        sleep.stages =
            listOf(
                SleepStageInterval(night.startedWall, night.endedWall, SleepStage.REM, originId = "a", recordId = "1", modifiedAtWall = 1),
                SleepStageInterval(night.startedWall, night.endedWall, SleepStage.LIGHT, originId = "b", recordId = "2", modifiedAtWall = 1),
            )
        sleep.access = HealthAccess.GRANTED
        val state = viewModel(2L).uiState.value
        assertThat(state.remHitRate).isNull()
        assertThat(state.trace?.sleep?.needsChoice).isTrue()
    }

    @Test
    fun wearable_unknownStage_isNotAHitRateDenominator() = runTest(mainDispatcherRule.testDispatcher) {
        sleep.stages = listOf(SleepStageInterval(WALL0 + 280 * MIN, WALL0 + 330 * MIN, SleepStage.UNKNOWN))
        sleep.access = HealthAccess.GRANTED
        assertThat(viewModel(2L).uiState.value.remHitRate).isNull()
    }

    @Test
    fun useDaytimeLight_clearsTheLatchWithoutReplacingADayTheme() = runTest(mainDispatcherRule.testDispatcher) {
        val repo = FakeSettingsRepository(ZenSettings(theme = ThemeMode.DYNAMIC, autoNightAmber = false, nightSafeLatched = true))
        val vm = viewModel(2L, settings = repo)
        vm.useDaytimeLight()
        runCurrent()
        assertThat(repo.current.nightSafeLatched).isFalse()
        assertThat(repo.current.theme).isEqualTo(ThemeMode.DYNAMIC)
    }

    private class MemoryDrafts : RecallDraftStore {
        val texts = MutableStateFlow<Map<Long, String>>(emptyMap())
        val clearedPrompts = mutableListOf<Long>()
        override val promptNightId: Flow<Long?> = MutableStateFlow(null)

        override fun observeDraft(nightId: Long): Flow<String> = texts.map { it[nightId].orEmpty() }

        override fun observePreferredOrigin(nightId: Long): Flow<String?> = flowOf(null)

        override fun observePreferredOrigins(): Flow<Map<Long, String>> = flowOf(emptyMap())

        override suspend fun saveDraft(nightId: Long, text: String, atWallMs: Long) {
            texts.value = texts.value + (nightId to text)
        }

        override suspend fun markUnfinished(nightId: Long) = Unit

        override suspend fun clearPrompt(nightId: Long) {
            clearedPrompts += nightId
        }

        override suspend fun setPreferredOrigin(nightId: Long, originId: String) = Unit

        override suspend fun clearNight(nightId: Long) = Unit

        override suspend fun clearAll() = Unit
    }

    // K3: voice memos.

    @Test
    fun memos_listOnlyBookmarksWithAMemo_withTheirLengths() = runTest(mainDispatcherRule.testDispatcher) {
        val state = viewModel(3L).uiState.value

        assertThat(state.memos.map { it.name }).containsExactly(memoA, memoB).inOrder()
        assertThat(state.memos.map { it.durationMs }).containsExactly(42_000L, 9_000L).inOrder()
        assertThat(state.memos.first().atWall).isEqualTo(bookmark(100).atWall)
        assertThat(state.playback).isNull()
    }

    @Test
    fun toggle_playsPausesAndResumesWhereItLeftOff_oneMemoAtATime() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)

        vm.toggleMemo(memoA)
        runCurrent()
        player.position = 5_000L
        advanceTimeBy(250L)
        assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoA, 5_000L, playing = true))

        vm.toggleMemo(memoA)
        runCurrent()
        assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoA, 5_000L, playing = false))
        assertThat(player.playing).isFalse()

        vm.toggleMemo(memoA)
        runCurrent()
        assertThat(player.position).isEqualTo(5_000L)

        vm.toggleMemo(memoB)
        runCurrent()
        assertThat(player.loaded).isEqualTo(memoB)
        assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoB, 0L, playing = true))
        vm.toggleMemo(memoB)
    }

    @Test
    fun playingToTheEnd_rewindsTheMemo() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        vm.toggleMemo(memoB)
        runCurrent()

        player.finish()
        runCurrent()

        assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoB, 0L, playing = false))
    }

    @Test
    fun scrubbing_movesTheLoadedMemo_orCuesAnotherOne() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        vm.toggleMemo(memoA)
        runCurrent()

        vm.seekMemo(memoA, 30_000L)
        runCurrent()
        assertThat(player.position).isEqualTo(30_000L)

        vm.seekMemo(memoB, 4_000L)
        runCurrent()
        assertThat(player.playing).isFalse()
        assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoB, 4_000L, playing = false))
        vm.toggleMemo(memoB)
        runCurrent()
        assertThat(player.position).isEqualTo(4_000L)
        vm.toggleMemo(memoB)
    }

    /** Deletes [memoA] and returns the key its Undo is offered under. */
    private fun TestScope.deleteFirstMemo(vm: NightSummaryViewModel): Long {
        vm.deleteMemo(1L)
        runCurrent()
        return requireNotNull(vm.uiState.value.pendingMemoDelete).eventId
    }

    @Test
    fun deleteMemo_stopsAndHidesIt_butKeepsTheFileWhileUndoIsOffered() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        vm.toggleMemo(memoA)
        runCurrent()

        deleteFirstMemo(vm)

        assertThat(history.deletedMemos).isEmpty()
        assertThat(player.releases).isEqualTo(1)
        val state = vm.uiState.value
        assertThat(state.playback).isNull()
        assertThat(state.memos.map { it.name }).containsExactly(memoB)
        assertThat(state.pendingMemoDelete?.name).isEqualTo(memoA)
    }

    @Test
    fun undoDeleteMemo_bringsItBack_andDeletesNothing() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        val key = deleteFirstMemo(vm)

        vm.undoDeleteMemo(key)
        vm.commitDeleteMemo(key)
        runCurrent()

        assertThat(history.deletedMemos).isEmpty()
        assertThat(vm.uiState.value.memos.map { it.name }).containsExactly(memoA, memoB).inOrder()
        assertThat(vm.uiState.value.pendingMemoDelete).isNull()
    }

    @Test
    fun theMemoIsDeletedOnceUndoGoesAway_keepingTheBookmark() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        val key = deleteFirstMemo(vm)

        vm.commitDeleteMemo(key)
        runCurrent()

        assertThat(history.deletedMemos).containsExactly(memoA)
        assertThat(vm.uiState.value.memos.map { it.name }).containsExactly(memoB)
        assertThat(vm.uiState.value.record?.bookmarks).hasSize(3)
    }

    @Test
    fun leavingTheSummary_deletesAMemoStillPending() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        val store = ViewModelStore().apply { put("summary", vm) }
        deleteFirstMemo(vm)

        store.clear()
        runCurrent()

        assertThat(history.deletedMemos).containsExactly(memoA)
    }

    /** Clears the ViewModel afterwards, so a failed assertion cannot leave its progress loop running. */
    private inline fun NightSummaryViewModel.closing(block: () -> Unit) {
        val store = ViewModelStore().apply { put("summary", this@closing) }
        try {
            block()
        } finally {
            store.clear()
        }
    }

    @Test
    fun anInterruption_showsTheMemoPausedWhereItStopped() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        vm.closing {
            vm.toggleMemo(memoA)
            runCurrent()
            player.position = 7_000L

            player.interrupt()
            runCurrent()

            assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoA, 7_000L, playing = false))
        }
    }

    @Test
    fun pauseMemo_pausesWhatIsPlaying() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        vm.closing {
            vm.toggleMemo(memoA)
            runCurrent()
            player.position = 3_000L

            vm.pauseMemo()
            runCurrent()

            assertThat(player.playing).isFalse()
            assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoA, 3_000L, playing = false))
        }
    }

    @Test
    fun pausingWhileAMemoIsStillPreparing_neverStartsIt() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        vm.closing {
            val preparing = CompletableDeferred<Unit>()
            player.preparing = preparing
            vm.toggleMemo(memoA)
            runCurrent()
            assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoA, 0L, playing = true))

            vm.toggleMemo(memoA)
            preparing.complete(Unit)
            runCurrent()

            assertThat(player.playing).isFalse()
            assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoA, 0L, playing = false))
        }
    }

    @Test
    fun choosingAnotherMemoWhileOnePrepares_playsOnlyTheSecond() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(3L)
        vm.closing {
            val preparing = CompletableDeferred<Unit>()
            player.preparing = preparing
            vm.toggleMemo(memoA)
            runCurrent()

            vm.toggleMemo(memoB)
            // A scrub before it is ready is kept.
            vm.seekMemo(memoB, 2_000L)
            preparing.complete(Unit)
            runCurrent()

            assertThat(player.loaded).isEqualTo(memoB)
            assertThat(player.position).isEqualTo(2_000L)
            assertThat(vm.uiState.value.playback).isEqualTo(MemoPlayback(memoB, 2_000L, playing = true))
        }
    }

    @Test
    fun anUnreadableMemo_doesNotPlay() = runTest(mainDispatcherRule.testDispatcher) {
        history.add(record(id = 9L, events = listOf(bookmark(10).copy(audioMemo = "night_9_9.m4a"))))
        val vm = viewModel(9L)

        assertThat(vm.uiState.value.memos.single().durationMs).isNull()
        vm.toggleMemo("night_9_9.m4a")
        runCurrent()
        assertThat(vm.uiState.value.playback).isNull()
    }

    @Test
    fun wearable_beforeOptingIn_offersTheSync_andReadsNothing() = runTest(mainDispatcherRule.testDispatcher) {
        val state = viewModel(2L).uiState.value
        assertThat(state.health).isEqualTo(HealthAccess.NOT_GRANTED)
        assertThat(state.sleepStages).isNull()
        assertThat(state.remHitRate).isNull()
        assertThat(sleep.reads).isEmpty()
    }

    @Test
    fun wearable_onceAllowed_readsTheNightsStages_andScoresTheChimes() = runTest(mainDispatcherRule.testDispatcher) {
        sleep.stages =
            listOf(
                SleepStageInterval(WALL0 + 280 * MIN, WALL0 + 300 * MIN + 30_000L, SleepStage.REM),
                SleepStageInterval(WALL0 + 300 * MIN + 30_000L, WALL0 + 330 * MIN, SleepStage.LIGHT),
            )
        val vm = viewModel(2L)

        sleep.access = HealthAccess.GRANTED
        vm.onHealthPermissionResult(granted = true)
        runCurrent()

        val state = vm.uiState.value
        assertThat(state.health).isEqualTo(HealthAccess.GRANTED)
        assertThat(state.healthDenied).isFalse()
        assertThat(state.sleepStages).hasSize(2)
        // Chime at 300 min lands in REM; the one at 301 min in light sleep.
        assertThat(state.remHitRate).isEqualTo(RemHitRate(hits = 1, cues = 2))
    }

    // Back from Fitbit with the permission already granted, the StateFlow saw GRANTED again and read nothing.
    @Test
    fun wearable_resumingWithAccessAlreadyGranted_readsTheNightAgain() = runTest(mainDispatcherRule.testDispatcher) {
        sleep.access = HealthAccess.GRANTED
        val vm = viewModel(2L)
        assertThat(sleep.reads).hasSize(1)
        assertThat(vm.uiState.value.sleepStages).isEmpty()

        // Fitbit synced the night while Zen was in the background.
        sleep.stages = listOf(SleepStageInterval(WALL0 + 280 * MIN, WALL0 + 330 * MIN, SleepStage.REM))
        vm.refreshHealth()
        runCurrent()

        assertThat(sleep.reads).hasSize(2)
        assertThat(vm.uiState.value.sleepStages).hasSize(1)
    }

    @Test
    fun wearable_refused_pointsToHealthConnect() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(2L)
        vm.onHealthPermissionResult(granted = false)
        runCurrent()
        assertThat(vm.uiState.value.healthDenied).isTrue()
        assertThat(vm.uiState.value.sleepStages).isNull()
    }

    @Test
    fun wearable_allowedButNothingSynced_saysSo() = runTest(mainDispatcherRule.testDispatcher) {
        sleep.access = HealthAccess.GRANTED
        val state = viewModel(2L).uiState.value
        assertThat(state.sleepStages).isEmpty()
        assertThat(state.remHitRate).isNull()
    }
}
