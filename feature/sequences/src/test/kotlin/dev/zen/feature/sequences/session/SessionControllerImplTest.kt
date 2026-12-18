package dev.zen.feature.sequences.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.BellCue
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeInputKind
import dev.zen.core.common.PracticeInputSource
import dev.zen.core.common.ReceiptStatus
import dev.zen.core.database.dao.SessionLogDao
import dev.zen.core.database.entity.ArrivalAggregate
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.core.datastore.ActiveSessionDataStore
import dev.zen.core.datastore.ActiveSessionSnapshot
import dev.zen.core.testing.FakeActivePracticeCoordinator
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.FakePranicWavePlayer
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.feature.sequences.domain.ArrivalObservation
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.GroundArm
import dev.zen.feature.sequences.domain.GroundMode
import dev.zen.feature.sequences.domain.GroundProfile
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.PranicWaveConfig
import dev.zen.feature.sequences.domain.RoundStep
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.TapFeedback
import dev.zen.feature.sequences.domain.WaveModality
import dev.zen.feature.sequences.domain.groundHash
import dev.zen.feature.sequences.domain.playedStages
import dev.zen.feature.sequences.testing.FakeSequenceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SessionControllerImplTest {
    private class FakeAlarms : SessionAlarms {
        data class Armed(
            val token: String,
            val seq: Int,
            val atElapsed: Long,
        )

        var armed: Armed? = null
        var cancels = 0

        override fun schedule(token: String, sequenceNumber: Int, triggerAtElapsed: Long) {
            armed = Armed(token, sequenceNumber, triggerAtElapsed)
        }

        override fun cancel() {
            armed = null
            cancels++
        }
    }

    private class FakeSnapshots : ActiveSessionDataStore {
        val state = MutableStateFlow<ActiveSessionSnapshot?>(null)
        override val snapshot: Flow<ActiveSessionSnapshot?> = state
        var failSaves = false

        override suspend fun get() = state.value

        override suspend fun save(snapshot: ActiveSessionSnapshot) {
            if (failSaves) throw java.io.IOException("Simulated disk full")
            state.value = snapshot
        }

        override suspend fun clear() {
            state.value = null
        }
    }

    private class FakeLogDao : SessionLogDao {
        val retained = mutableListOf<ArrivalAggregate>()
        override suspend fun keepArrival(row: ArrivalAggregate) {
            retained += row
        }
        override suspend fun arrivals(id: Long) = retained.filter { it.sessionId == id }

        override suspend fun insertLink(link: dev.zen.core.database.entity.ResonanceLink) = Unit

        val logs = mutableListOf<SessionLogEntity>()

        override suspend fun insert(log: SessionLogEntity): Long {
            logs += log
            return logs.size.toLong()
        }

        override suspend fun insertOrIgnore(log: SessionLogEntity): Long {
            val token = log.practiceToken
            if (token != null && logs.any { it.practiceToken == token }) return -1L
            logs += log.copy(id = logs.size.toLong() + 1L)
            return logs.size.toLong()
        }

        override suspend fun idByPracticeToken(token: String): Long? = logs.firstOrNull { it.practiceToken == token }?.id

        override fun observeAll(): Flow<List<SessionLogEntity>> = emptyFlow()

        override suspend fun getById(id: Long) = logs.getOrNull(id.toInt() - 1)

        override suspend fun deleteSit(id: Long) = Unit

        override suspend fun deleteLinks(id: Long) = Unit
    }

    private val clock = FakeClock(initialElapsedRealtimeMs = 1_000_000L, initialWallTimeMillis = 1_700_000_000_000L)
    private val alarms = FakeAlarms()
    private val snapshots = FakeSnapshots()
    private val logDao = FakeLogDao()
    private val bellPlayer = FakeBellPlayer()
    private val haptics = FakeHapticCuePlayer()
    private val wave = FakePranicWavePlayer()
    private val coordinator = FakeActivePracticeCoordinator()
    private var bootCount = 42
    private var serviceStarts = 0
    private var serviceThrows = false

    private val soft = Bell("bowl_soft")
    private val chime = Bell("chime_wood")
    private val startBell = Bell("bell_tingsha")
    private val finalBell = Bell("gong_temple", strikes = 3)

    private fun sequence(vararg specs: StageSpec, prep: Duration = Duration.ZERO, id: Long = 1L) = MeditationSequence(
        id = SequenceId(id),
        name = "Dawn",
        stages = specs.mapIndexed { i, spec -> Stage(StageId(i + 1L), "", spec, if (i == 0) chime else soft) },
        prepDuration = prep,
        startBell = startBell,
        finalBell = finalBell,
        sortOrder = 0,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    private fun TestScope.controller(vararg sequences: MeditationSequence) = controller(FakeSequenceRepository(sequences.toList()))

    private fun TestScope.controller(repository: FakeSequenceRepository, appScope: CoroutineScope = backgroundScope) = SessionControllerImpl(
        clock = clock,
        repository = repository,
        sessionLogDao = logDao,
        activeSessionDataStore = snapshots,
        alarms = alarms,
        bellPlayer = bellPlayer,
        haptics = haptics,
        wavePlayer = wave,
        settingsRepository = FakeSettingsRepository(),
        coordinator = coordinator,
        serviceLauncher = {
            serviceStarts++
            if (serviceThrows) throw IllegalStateException("ForegroundServiceStartNotAllowedException")
        },
        bootCountProvider = { bootCount },
        appScope = appScope,
    )

    private val token: String get() = alarms.armed?.token.orEmpty()

    @Test fun groundRejectsStaleAndFailedCommandsThenAcknowledgesOneDurableBead() = runTest {
        val seq = sequence(StageSpec.Count(3, minIntervalMs = 0)).copy(startBell = null)
        val controller = controller(seq)
        val arm = GroundArm(GroundMode.COUNT, GroundProfile(0.015, 0.033, 10, 0.005), false, seq.stages.toString().groundHash(), "local")
        assertThat(controller.startGround(seq.id, SadhanaDepth.DAILY, arm.copy(planHash = "stale"))).isEqualTo(StartResult.GROUND_UNAVAILABLE)
        assertThat(controller.startGround(seq.id, SadhanaDepth.DAILY, arm)).isEqualTo(StartResult.STARTED)
        val active = requireNotNull(controller.session.value)
        clock.advanceByMillis(1000000L)
        val now = clock.elapsedRealtime()
        val transition = active.runtime.transitionSeq
        controller.groundEvent("stale", transition, now, GroundEvent.PAIR)
        controller.groundEvent(active.token, transition, now - 500, GroundEvent.PAIR)
        snapshots.failSaves = true
        controller.groundEvent(active.token, transition, now, GroundEvent.PAIR)
        assertThat(controller.session.value?.runtime?.totalBreathsCounted).isEqualTo(0)
        assertThat(haptics.calls).isEmpty()
        snapshots.failSaves = false
        controller.groundEvent(active.token, transition, now, GroundEvent.PAIR)
        assertThat(haptics.calls).containsExactly("bead")
        val snapshot = SessionRuntimeCodec.decode(requireNotNull(snapshots.state.value).payloadJson)
        assertThat(snapshot?.ground?.lastAccepted).isEqualTo(now)
        assertThat(snapshot?.totalBreathsCounted).isEqualTo(1)
        assertThat(controller.recordCountTap(false)).isNull()
        controller.groundEvent(active.token, transition, now, GroundEvent.SUSPEND)
        assertThat(controller.session.value?.runtime?.ground?.listeningSince).isNull()
    }

    @Test fun stopArrivalStartsPracticeOnceAndLinksConsentedAggregate() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes)))
        val before = ArrivalObservation(8000, "MARKED", 100, clock.currentTimeMillis())
        val plan = ArrivalPreludePlan(4000, 4000, WaveModality.HAPTIC, before)
        controller.startWithArrival(SequenceId(1L), SadhanaDepth.DAILY, plan)
        runCurrent()
        assertThat(wave.lastCue?.limitMs).isEqualTo(60_000L)
        assertThat(bellPlayer.played).isEmpty()
        controller.stopArrival()
        controller.stopArrival()
        runCurrent()
        assertThat(bellPlayer.played).hasSize(1)
        controller.end()
        runCurrent()
        assertThat(logDao.arrivals(1).single().cycleMs).isEqualTo(8000L)
    }

    @Test
    fun start_armsFirstBoundary_persistsSnapshot_startsServiceAndRingsStartBell() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(2.minutes)))

        assertThat(controller.start(SequenceId(1L))).isEqualTo(StartResult.STARTED)
        runCurrent()

        assertThat(alarms.armed?.atElapsed).isEqualTo(1_060_000L)
        assertThat(alarms.armed?.seq).isEqualTo(0)
        assertThat(snapshots.state.value?.token).isEqualTo(token)
        assertThat(snapshots.state.value?.bootCount).isEqualTo(42)
        assertThat(snapshots.state.value?.plannedEndWallMs).isEqualTo(1_700_000_000_000L + 180_000L)
        assertThat(serviceStarts).isEqualTo(1)
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.SEQUENCE)
        assertThat(bellPlayer.played.map { it.first }).containsExactly(BellCue("bell_tingsha"))
    }

    @Test
    fun start_atShortDepth_playsAScaledPlan_withoutChangingTheStoredSequence() = runTest {
        val stored = sequence(StageSpec.Timed(10.minutes), StageSpec.Count(24, 12, 500L))
        val repository = FakeSequenceRepository(listOf(stored))
        val controller = controller(repository)

        assertThat(controller.start(SequenceId(1L), SadhanaDepth.SHORT)).isEqualTo(StartResult.STARTED)
        runCurrent()

        val plan = controller.session.value?.runtime?.plan
        assertThat(plan?.depth).isEqualTo(SadhanaDepth.SHORT)
        assertThat((plan?.stages?.get(0)?.spec as StageSpec.Timed).duration).isEqualTo(6.5.minutes)
        assertThat((plan.stages[1].spec as StageSpec.Count).targetCount).isEqualTo(12)
        assertThat(alarms.armed?.atElapsed).isEqualTo(1_000_000L + 390_000L)
        assertThat(repository.getSequence(SequenceId(1L))).isEqualTo(stored)
        assertThat(repository.saved).isEmpty()

        // The depth survives process death with the snapshot.
        val restored = controller(repository)
        restored.restoreIfNeeded()
        assertThat(restored.session.value?.runtime?.plan).isEqualTo(plan)
    }

    @Test
    fun start_withHarmonicProgression_ringsTheLadderAtEachStageOpening() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes)).copy(harmonicProgression = true))

        controller.start(SequenceId(1L), SadhanaDepth.DEEP)
        runCurrent()
        repeat(3) { seq ->
            clock.advanceByMillis(60_000L)
            controller.onAlarm(token, seq)
            runCurrent()
        }

        assertThat(bellPlayer.played.map { it.first.soundId })
            .containsExactly("bowl_c3", "bowl_eb3", "bowl_g3", "gong_temple")
            .inOrder()
    }

    @Test
    fun start_isRefusedWhileAnotherPracticeIsActive() = runTest {
        coordinator.setActive(ActivePracticeType.LIMINAL)
        val controller = controller(sequence(StageSpec.Timed(1.minutes)))
        assertThat(controller.start(SequenceId(1L))).isEqualTo(StartResult.BUSY)
        assertThat(controller.start(SequenceId(99L))).isEqualTo(StartResult.NOT_FOUND)
        assertThat(alarms.armed).isNull()
    }

    // #63: a sequence saved over the cap before the editor enforced it is refused, not unrolled into thousands of stages.
    @Test
    fun start_refusesASequenceThatPlaysMoreThanTheCap_andTouchesNothing() = runTest {
        val block = StageSpec.Rounds(steps = List(8) { RoundStep("Step $it", 10.seconds) }, rounds = 108, restBetween = 5.seconds)
        val controller = controller(sequence(block, block))

        assertThat(controller.start(SequenceId(1L))).isEqualTo(StartResult.TOO_LONG)

        assertThat(controller.session.value).isNull()
        assertThat(snapshots.state.value).isNull()
        assertThat(alarms.armed).isNull()
        assertThat(serviceStarts).isEqualTo(0)
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.NONE)
    }

    @Test
    fun start_acceptsASequenceRightAtTheCap() = runTest {
        // 8 x 108 = 864, plus 8 x 15 + 14 breaks = 134, plus two Timed stages: 1,000.
        val long = StageSpec.Rounds(steps = List(8) { RoundStep("Step $it", 10.seconds) }, rounds = 108)
        val short = StageSpec.Rounds(steps = List(8) { RoundStep("Step $it", 10.seconds) }, rounds = 15, restBetween = 5.seconds)
        val specs = arrayOf(long, short, StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes))
        assertThat(specs.sumOf { it.playedStages }).isEqualTo(SequenceRules.PLAYED_STAGES_MAX)

        assertThat(controller(sequence(*specs)).start(SequenceId(1L))).isEqualTo(StartResult.STARTED)
    }

    @Test
    fun alarm_advancesRearmsAndRingsAsynchronously_whilePauseIsNeverBlockedByTheBell() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(2.minutes)))
        controller.start(SequenceId(1L))
        runCurrent()
        bellPlayer.finishAll()

        clock.advanceByMillis(60_000L)
        controller.onAlarm(token, sequenceNumber = 0)
        runCurrent()

        assertThat(controller.session.value?.runtime?.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(alarms.armed?.seq).isEqualTo(1)
        assertThat(alarms.armed?.atElapsed).isEqualTo(1_180_000L)
        assertThat(bellPlayer.played.last().first).isEqualTo(BellCue("chime_wood"))
        // The fake bell never finishes on its own; pause() must still return immediately and stop it.
        assertThat(bellPlayer.isPlaying.value).isTrue()

        controller.pause()
        assertThat(bellPlayer.stopCount).isEqualTo(1)
        assertThat(controller.session.value?.runtime?.isPaused).isTrue()
        assertThat(alarms.armed).isNull()
        assertThat(haptics.calls).contains("milestone")
    }

    @Test
    fun staleOrDuplicateAlarms_areIgnored() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes)))
        controller.start(SequenceId(1L))
        clock.advanceByMillis(60_000L)
        controller.onAlarm(token, 0)
        val afterFirst = controller.session.value

        controller.onAlarm(token, 0)
        controller.onAlarm("someone-else", 1)
        clock.advanceByMillis(60_000L)
        controller.onAlarm("someone-else", 1)

        assertThat(controller.session.value).isEqualTo(afterFirst)
    }

    @Test
    fun earlyAlarmDelivery_rearmsTheSameBoundary() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes)))
        controller.start(SequenceId(1L))
        clock.advanceByMillis(59_990L)

        controller.onAlarm(token, 0)

        assertThat(controller.session.value?.runtime?.cursor).isEqualTo(RuntimeCursor.InStage(0))
        assertThat(alarms.armed?.atElapsed).isEqualTo(1_060_000L)
    }

    @Test
    fun finalBoundary_logsCompletedSession_andClearsEverything() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes), prep = 10.seconds))
        controller.start(SequenceId(1L))
        val sessionToken = token
        clock.advanceByMillis(10_000L + 120_000L + 400L)

        controller.onAlarm(sessionToken, 0)
        runCurrent()

        val runtime = controller.session.value?.runtime
        assertThat(runtime?.isFinished).isTrue()
        val log = logDao.logs.single()
        assertThat(log.outcome).isEqualTo("COMPLETED")
        assertThat(log.meditatedSeconds).isEqualTo(120)
        assertThat(log.plannedSeconds).isEqualTo(120)
        assertThat(log.stagesCompleted).isEqualTo(2)
        assertThat(log.sequenceId).isEqualTo(1L)
        assertThat(log.stagesJson).contains("\"COMPLETED\"")
        assertThat(snapshots.state.value).isNull()
        assertThat(alarms.armed).isNull()
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.NONE)
        // Catch-up across prep + 2 stages plays only the latest bell.
        assertThat(bellPlayer.played.last().first).isEqualTo(BellCue("gong_temple", strikes = 3))
    }

    @Test
    fun countTaps_driveHapticsAndAutoAdvance() = runTest {
        val controller = controller(sequence(StageSpec.Count(targetCount = 2, milestoneEvery = 0, minIntervalMs = 500L), StageSpec.Timed(1.minutes)))
        controller.start(SequenceId(1L))

        clock.advanceByMillis(1_000L)
        assertThat(controller.recordCountTap()).isEqualTo(TapFeedback.Bead)
        clock.advanceByMillis(100L)
        assertThat(controller.recordCountTap()).isNull()
        clock.advanceByMillis(1_000L)
        assertThat(controller.recordCountTap()).isEqualTo(TapFeedback.StageComplete)
        runCurrent()

        assertThat(haptics.calls).containsExactly("receipt")
        assertThat(controller.session.value?.runtime?.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(alarms.armed?.atElapsed).isEqualTo(clock.elapsedRealtime() + 60_000L)
        assertThat(bellPlayer.played.last().first).isEqualTo(BellCue("chime_wood"))
        assertThat(snapshots.state.value?.plannedEndWallMs).isNotNull()
    }

    @Test
    fun endEarly_logsEndedEarlyWithoutFinalBell() = runTest {
        val controller = controller(sequence(StageSpec.Timed(10.minutes)))
        controller.start(SequenceId(1L))
        runCurrent()
        val bellsBefore = bellPlayer.played.size
        clock.advanceByMillis(90_000L)

        controller.end()
        runCurrent()

        assertThat(logDao.logs.single().outcome).isEqualTo("ENDED_EARLY")
        assertThat(logDao.logs.single().meditatedSeconds).isEqualTo(90)
        assertThat(bellPlayer.played).hasSize(bellsBefore)
        assertThat(bellPlayer.stopCount).isEqualTo(1)
        assertThat(controller.session.value?.runtime?.outcome).isEqualTo(SessionOutcome.ENDED_EARLY)
    }

    @Test
    fun pauseResume_shiftsTheAlarm() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes)))
        controller.start(SequenceId(1L))
        clock.advanceByMillis(10_000L)
        controller.pause()
        clock.advanceByMillis(30_000L)
        controller.resume()

        assertThat(alarms.armed?.atElapsed).isEqualTo(1_090_000L)
        assertThat(haptics.calls).containsExactly("milestone", "hold").inOrder()
    }

    @Test
    fun restore_afterProcessDeath_rebuildsAndRearmsWithoutRinging() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes))).start(SequenceId(1L))
        runCurrent()
        val sessionToken = token
        alarms.armed = null

        // New process: fresh controller, same durable snapshot. The boundary already passed.
        clock.advanceByMillis(70_000L)
        val restored = controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes)))
        val bellsBefore = bellPlayer.played.size
        restored.restoreIfNeeded()

        assertThat(restored.session.value?.token).isEqualTo(sessionToken)
        assertThat(restored.session.value?.runtime?.cursor).isEqualTo(RuntimeCursor.InStage(0))
        assertThat(alarms.armed).isEqualTo(FakeAlarms.Armed(sessionToken, 0, 1_060_000L))
        assertThat(bellPlayer.played).hasSize(bellsBefore)

        // The overdue alarm then fires and rings exactly once.
        restored.onAlarm(sessionToken, 0)
        runCurrent()
        assertThat(restored.session.value?.runtime?.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(bellPlayer.played).hasSize(bellsBefore + 1)
    }

    @Test
    fun alarmInFreshProcess_restoresThenHandles() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes))).start(SequenceId(1L))
        val sessionToken = token
        clock.advanceByMillis(60_000L)

        val fresh = controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes)))
        fresh.onAlarm(sessionToken, 0)

        assertThat(fresh.session.value?.runtime?.cursor).isEqualTo(RuntimeCursor.InStage(1))
    }

    @Test
    fun restore_whileANightHoldsTheClaim_startsNothingAndKeepsTheSnapshot() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes))).start(SequenceId(1L))
        runCurrent()
        val saved = snapshots.state.value
        coordinator.setActive(ActivePracticeType.LIMINAL)
        alarms.armed = null
        val startsBefore = serviceStarts

        val restored = controller(sequence(StageSpec.Timed(1.minutes)))
        restored.restoreIfNeeded()

        assertThat(restored.session.value).isNull()
        assertThat(alarms.armed).isNull()
        assertThat(serviceStarts).isEqualTo(startsBefore)
        assertThat(snapshots.state.value).isEqualTo(saved)
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.LIMINAL)
    }

    // Batch 4: a Start tapped in a fresh process before the restore initializer ran overwrote the saved sit unlogged.
    @Test
    fun startInAFreshProcess_beforeRestore_resumesTheSavedSitInsteadOfOverwritingIt() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes))).start(SequenceId(1L))
        runCurrent()
        val saved = snapshots.state.value

        val fresh = controller(sequence(StageSpec.Timed(1.minutes)))
        val result = fresh.start(SequenceId(1L))

        assertThat(result).isEqualTo(StartResult.BUSY)
        assertThat(fresh.session.value?.token).isEqualTo(saved?.token)
        assertThat(snapshots.state.value?.token).isEqualTo(saved?.token)
        assertThat(logDao.logs).isEmpty()
    }

    @Test
    fun startInAFreshProcess_afterAReboot_logsTheSavedSitThenStarts() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes))).start(SequenceId(1L))
        runCurrent()
        val saved = snapshots.state.value
        bootCount = 43

        val fresh = controller(sequence(StageSpec.Timed(1.minutes)))
        val result = fresh.start(SequenceId(1L))

        assertThat(result).isEqualTo(StartResult.STARTED)
        assertThat(logDao.logs.single().outcome).isEqualTo("INTERRUPTED")
        assertThat(snapshots.state.value?.token).isNotEqualTo(saved?.token)
    }

    @Test
    fun restore_afterReboot_logsInterruptedAndClears() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes))).start(SequenceId(1L))
        bootCount = 43

        val restored = controller(sequence(StageSpec.Timed(1.minutes)))
        restored.restoreIfNeeded()

        assertThat(restored.session.value).isNull()
        assertThat(logDao.logs.single().outcome).isEqualTo("INTERRUPTED")
        assertThat(snapshots.state.value).isNull()
        assertThat(coordinator.activePractice.value).isEqualTo(ActivePracticeType.NONE)
    }

    @Test
    fun restore_longPastPlannedEnd_logsInterrupted() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes))).start(SequenceId(1L))
        clock.advanceByMillis(60_000L + 61 * 60_000L)

        val restored = controller(sequence(StageSpec.Timed(1.minutes)))
        restored.restoreIfNeeded()

        assertThat(restored.session.value).isNull()
        assertThat(logDao.logs.single().outcome).isEqualTo("INTERRUPTED")
    }

    @Test
    fun backgroundServiceStartRefused_doesNotCrash_andStillRearms() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes))).start(SequenceId(1L))
        alarms.armed = null
        serviceThrows = true

        val restored = controller(sequence(StageSpec.Timed(1.minutes)))
        restored.restoreIfNeeded()

        assertThat(restored.session.value).isNotNull()
        assertThat(alarms.armed).isNotNull()
    }

    @Test
    fun dismissFinished_onlyClearsFinishedSessions() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes)))
        controller.start(SequenceId(1L))
        controller.dismissFinished()
        assertThat(controller.session.value).isNotNull()

        controller.end()
        controller.dismissFinished()
        assertThat(controller.session.value).isNull()
    }

    // ---- Organic Pranic Wave (K1) -------------------------------------------------------------

    /** 8 s cycles, no holds. */
    private val pacer = PranicWaveConfig(inhaleMs = 4_000L, crownHoldMs = 0L, exhaleMs = 4_000L, rootHoldMs = 0L)

    @Test
    fun waveStage_startsThePlayerWithTheStage_andStopsItAtTheStageChange() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes, wave = pacer), StageSpec.Timed(1.minutes)))
        controller.start(SequenceId(1L))

        assertThat(wave.calls).containsExactly("start@0")
        assertThat(wave.lastCue?.tone).isTrue()
        assertThat(wave.lastCue?.haptics).isFalse()
        assertThat(wave.lastCue?.timing?.inhaleMs).isEqualTo(4_000L)

        clock.advanceByMillis(60_000L)
        controller.onAlarm(token, 0)
        assertThat(controller.session.value?.runtime?.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(wave.calls).containsExactly("start@0", "stop").inOrder()
    }

    // Stopping the outgoing wave cancels the shared vibrator, so it must happen before the bell starts.
    @Test
    fun aStageChange_stopsTheWaveBeforeItRingsTheTransitionBell() = runTest {
        // Bells start at once here, as they can on the real app scope.
        val eager = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val controller =
            controller(
                FakeSequenceRepository(listOf(sequence(StageSpec.Timed(1.minutes, wave = pacer.copy(modality = WaveModality.HAPTIC)), StageSpec.Timed(1.minutes)))),
                appScope = eager,
            )
        controller.start(SequenceId(1L))
        val bellsBefore = bellPlayer.played.size
        var bellsAtStop = -1
        wave.onCall = { call -> if (call == "stop") bellsAtStop = bellPlayer.played.size }

        clock.advanceByMillis(60_000L)
        controller.onAlarm(token, 0)

        assertThat(bellsAtStop).isEqualTo(bellsBefore)
        assertThat(bellPlayer.played.last().first).isEqualTo(BellCue("chime_wood"))
    }

    @Test
    fun aCountTapEndingAWaveStage_stopsTheWaveBeforeItRingsTheTransitionBell() = runTest {
        val eager = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val controller =
            controller(
                FakeSequenceRepository(listOf(sequence(StageSpec.Count(1, minIntervalMs = 0L, wave = pacer.copy(modality = WaveModality.HAPTIC)), StageSpec.Timed(1.minutes)))),
                appScope = eager,
            )
        controller.start(SequenceId(1L))
        val bellsBefore = bellPlayer.played.size
        var bellsAtStop = -1
        wave.onCall = { call -> if (call == "stop") bellsAtStop = bellPlayer.played.size }

        assertThat(controller.recordCountTap()).isEqualTo(TapFeedback.StageComplete)

        assertThat(bellsAtStop).isEqualTo(bellsBefore)
        assertThat(bellPlayer.played.size).isEqualTo(bellsBefore + 1)
    }

    // #62: the incoming wave's first swell would replace the transition bell's on the shared vibrator.
    @Test
    fun aStageChangeIntoAVibratingWave_holdsTheWavesHapticsForTheBellsSwell() = runTest {
        val plan = sequence(StageSpec.Timed(1.minutes), StageSpec.Timed(1.minutes, wave = pacer.copy(modality = WaveModality.HAPTIC)))
        val sealed = plan.copy(stages = plan.stages.mapIndexed { i, stage -> if (i == 0) stage.copy(endBell = chime.copy(earsSealed = true)) else stage })
        val controller = controller(sealed)
        controller.start(SequenceId(1L))

        clock.advanceByMillis(60_000L)
        controller.onAlarm(token, 0)

        assertThat(wave.calls).containsExactly("start@0")
        assertThat(wave.lastHapticsAfterMs).isEqualTo(2_000L)
    }

    @Test
    fun aStartIntoAVibratingWave_holdsTheWavesHapticsForTheStartBell() = runTest {
        val plan = sequence(StageSpec.Timed(1.minutes, wave = pacer.copy(modality = WaveModality.BOTH)))
        val controller = controller(plan.copy(startBell = startBell.copy(strikes = 2, vibrate = true)))

        controller.start(SequenceId(1L))

        assertThat(wave.calls).containsExactly("start@0")
        assertThat(wave.lastHapticsAfterMs).isEqualTo(2_750L)
    }

    @Test
    fun aToneOnlyWave_isNotHeld() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes, wave = pacer)).copy(startBell = startBell.copy(earsSealed = true))).start(SequenceId(1L))

        assertThat(wave.calls).containsExactly("start@0")
        assertThat(wave.lastHapticsAfterMs).isEqualTo(0L)
    }

    @Test
    fun aVibratingWaveWithNoBellBesideIt_isNotHeld() = runTest {
        controller(sequence(StageSpec.Timed(1.minutes, wave = pacer.copy(modality = WaveModality.HAPTIC))).copy(startBell = null)).start(SequenceId(1L))

        assertThat(wave.calls).containsExactly("start@0")
        assertThat(wave.lastHapticsAfterMs).isEqualTo(0L)
    }

    // After Doze the alarm crossed into a vibrating wave stage: its first bead must not tick over the swell.
    @Test
    fun anOverdueAlarmIntoAHapticWaveStage_judgesTheBeadTickByTheNewStage() = runTest {
        val controller =
            controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Count(5, wave = pacer.copy(modality = WaveModality.HAPTIC), autoCountFromWave = true)))
        controller.start(SequenceId(1L))

        clock.advanceByMillis(69_000L)
        controller.onAlarm(token, alarms.armed?.seq ?: -1)

        val cursor = controller.session.value?.runtime?.cursor as RuntimeCursor.InStage
        assertThat(cursor.index).isEqualTo(1)
        assertThat(cursor.currentCount).isEqualTo(1)
        assertThat(haptics.calls).doesNotContain("bead")
        assertThat(haptics.calls).doesNotContain("receipt")
    }

    @Test
    fun anOverdueAlarmIntoAnAudioWaveStage_withATransitionBell_doesNotFireABeadTickOverTheBell() = runTest {
        val controller =
            controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Count(5, wave = pacer, autoCountFromWave = true)))
        controller.start(SequenceId(1L))
        runCurrent()
        val bellsBefore = bellPlayer.played.size

        clock.advanceByMillis(69_000L)
        controller.onAlarm(token, alarms.armed?.seq ?: -1)
        runCurrent()

        val cursor = controller.session.value?.runtime?.cursor as RuntimeCursor.InStage
        assertThat(cursor.index).isEqualTo(1)
        assertThat(cursor.currentCount).isEqualTo(1)
        assertThat(bellPlayer.played.size).isEqualTo(bellsBefore + 1)
        assertThat(haptics.calls).doesNotContain("bead")
        assertThat(haptics.calls).doesNotContain("receipt")
    }

    // A watch bead is ticked on the wrist; the phone in the lap or on the mat stays still.
    @Test
    fun aWristBead_countsWithoutVibratingThePhone_andAStageEndStillRings() = runTest {
        val controller = controller(sequence(StageSpec.Count(2, milestoneEvery = 0, minIntervalMs = 0L), StageSpec.Timed(1.minutes)))
        controller.start(SequenceId(1L))
        runCurrent()
        val bells = bellPlayer.played.size

        assertThat(controller.recordCountTap(feelOnPhone = false)).isEqualTo(TapFeedback.Bead)
        assertThat(controller.recordCountTap(feelOnPhone = false)).isEqualTo(TapFeedback.StageComplete)
        runCurrent()

        assertThat(haptics.calls).doesNotContain("bead")
        assertThat(haptics.calls).doesNotContain("receipt")
        assertThat(bellPlayer.played.size).isEqualTo(bells + 1)
    }

    @Test
    fun noWave_neverTouchesThePlayer() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes), StageSpec.Count(3)))
        controller.start(SequenceId(1L))
        controller.pause()
        controller.resume()
        controller.skip()
        controller.end()
        assertThat(wave.calls).isEmpty()
    }

    @Test
    fun consecutiveWaveStages_restartTheWaveFromZero() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes, wave = pacer), StageSpec.Count(5, wave = pacer.copy(modality = WaveModality.BOTH))))
        controller.start(SequenceId(1L))
        clock.advanceByMillis(60_000L)
        controller.onAlarm(token, 0)

        assertThat(wave.calls).containsExactly("start@0", "stop", "start@0").inOrder()
        assertThat(wave.lastCue?.haptics).isTrue()
    }

    @Test
    fun pause_haltsTheWaveBeforeTheSessionPauses_andResumeRestartsAtActiveStageTime() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes, wave = pacer)))
        controller.start(SequenceId(1L))
        var pausedAtHalt: Boolean? = null
        wave.onCall = { call -> if (call == "pause") pausedAtHalt = controller.session.value?.runtime?.isPaused }

        clock.advanceByMillis(5_000L)
        controller.pause()
        assertThat(wave.calls).containsExactly("start@0", "pause").inOrder()
        // Halted immediately: the session had not even committed its pause yet.
        assertThat(pausedAtHalt).isFalse()

        clock.advanceByMillis(30_000L)
        controller.resume()
        assertThat(wave.calls).containsExactly("start@0", "pause", "start@5000").inOrder()
    }

    @Test
    fun skip_stopsTheWaveImmediately() = runTest {
        val controller = controller(sequence(StageSpec.Count(24, wave = pacer, autoCountFromWave = true), StageSpec.Timed(1.minutes)))
        controller.start(SequenceId(1L))
        var cursorAtStop: RuntimeCursor? = null
        wave.onCall = { call -> if (call == "stop") cursorAtStop = controller.session.value?.runtime?.cursor }

        clock.advanceByMillis(3_000L)
        controller.skip()

        assertThat(cursorAtStop).isEqualTo(RuntimeCursor.InStage(0))
        assertThat(controller.session.value?.runtime?.cursor).isEqualTo(RuntimeCursor.InStage(1))
        assertThat(wave.calls).containsExactly("start@0", "stop").inOrder()
    }

    @Test
    fun end_stopsTheWaveImmediately_andOnce() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes, wave = pacer)))
        controller.start(SequenceId(1L))
        var finishedAtStop: Boolean? = null
        wave.onCall = { call -> if (call == "stop") finishedAtStop = controller.session.value?.runtime?.isFinished }

        clock.advanceByMillis(10_000L)
        controller.end()

        assertThat(finishedAtStop).isFalse()
        assertThat(controller.session.value?.runtime?.isFinished).isTrue()
        assertThat(wave.calls).containsExactly("start@0", "stop").inOrder()
    }

    @Test
    fun pausedSkip_doesNotRestartAWaveOnTheNextStageUntilResume() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes, wave = pacer), StageSpec.Timed(1.minutes, wave = pacer)))
        controller.start(SequenceId(1L))
        controller.pause()
        controller.skip()
        assertThat(controller.session.value?.runtime?.isPaused).isTrue()
        assertThat(wave.calls).containsExactly("start@0", "pause", "stop").inOrder()

        clock.advanceByMillis(2_000L)
        controller.resume()
        assertThat(wave.calls.last()).isEqualTo("start@0")
    }

    @Test
    fun autoCount_countsOneBeadPerCompletedCycle_withATick() = runTest {
        val controller = controller(sequence(StageSpec.Count(3, milestoneEvery = 0, wave = pacer, autoCountFromWave = true)))
        controller.start(SequenceId(1L))
        assertThat(alarms.armed?.atElapsed).isEqualTo(1_008_000L)

        clock.advanceByMillis(8_000L)
        controller.onAlarm(token, alarms.armed?.seq ?: -1)
        assertThat((controller.session.value?.runtime?.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(1)
        assertThat(haptics.calls).contains("bead")
        assertThat(alarms.armed?.atElapsed).isEqualTo(1_016_000L)
        // The wave keeps playing through its own beads.
        assertThat(wave.calls).containsExactly("start@0")

        // A manual tap still counts…
        clock.advanceByMillis(4_000L)
        assertThat(controller.recordCountTap()).isEqualTo(TapFeedback.Bead)

        // …and the next completed cycle finishes the round with the final bell.
        clock.advanceByMillis(4_000L)
        controller.onAlarm(token, alarms.armed?.seq ?: -1)
        runCurrent()
        assertThat(controller.session.value?.runtime?.isFinished).isTrue()
        assertThat(bellPlayer.played.last().first).isEqualTo(BellCue("gong_temple", strikes = 3))
        assertThat(wave.calls).containsExactly("start@0", "stop").inOrder()
        assertThat(logDao.logs.single().totalBreathsCounted).isEqualTo(3)
    }

    @Test
    fun autoCount_withWaveHaptics_leavesTheActuatorToTheSwell() = runTest {
        val controller = controller(sequence(StageSpec.Count(5, wave = pacer.copy(modality = WaveModality.HAPTIC), autoCountFromWave = true)))
        controller.start(SequenceId(1L))
        assertThat(wave.lastCue?.tone).isFalse()

        clock.advanceByMillis(8_000L)
        controller.onAlarm(token, alarms.armed?.seq ?: -1)
        assertThat((controller.session.value?.runtime?.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(1)
        assertThat(haptics.calls).doesNotContain("bead")
        assertThat(haptics.calls).doesNotContain("receipt")
    }

    @Test
    fun autoCountOff_waveStillPlays_butOnlyTapsCount() = runTest {
        val controller = controller(sequence(StageSpec.Count(5, wave = pacer)))
        controller.start(SequenceId(1L))
        assertThat(alarms.armed).isNull()
        assertThat(wave.calls).containsExactly("start@0")
    }

    @Test
    fun restore_resumesTheWaveAtTheActiveStageTime_andAutoCountCarriesOn() = runTest {
        controller(sequence(StageSpec.Count(24, wave = pacer, autoCountFromWave = true))).start(SequenceId(1L))
        val sessionToken = token
        clock.advanceByMillis(8_000L)
        val first = controller(sequence(StageSpec.Count(24, wave = pacer, autoCountFromWave = true)))
        first.onAlarm(sessionToken, 0)
        wave.calls.clear()

        // Process death 3 s into the second cycle; the new process restores without advancing.
        clock.advanceByMillis(3_000L)
        val restored = controller(sequence(StageSpec.Count(24, wave = pacer, autoCountFromWave = true)))
        restored.restoreIfNeeded()

        val cursor = restored.session.value?.runtime?.cursor as RuntimeCursor.InStage
        assertThat(cursor.currentCount).isEqualTo(1)
        assertThat(cursor.waveCyclesCounted).isEqualTo(1)
        assertThat(wave.calls).containsExactly("start@11000")
        assertThat(alarms.armed).isEqualTo(FakeAlarms.Armed(sessionToken, 1, 1_016_000L))
    }

    @Test
    fun handlePracticeInput_persistsReceiptLedger_rejectsOutOfOrder_andDeduplicatesRetries() = runTest {
        val controller = controller(sequence(StageSpec.Count(5, milestoneEvery = 0, minIntervalMs = 500L)))
        controller.start(SequenceId(1L))
        val sessionToken = requireNotNull(controller.session.value?.token)

        val input1 =
            PracticeInput(
                practiceToken = sessionToken,
                stageInstanceId = "0:1",
                eventId = "ev-1",
                inputKind = PracticeInputKind.COUNT_TAP,
                source = PracticeInputSource.WRIST,
                sourceSequence = 1L,
                sourceBootId = bootCount,
                ageMs = 150L,
            )
        val firstReceipt = controller.handlePracticeInput(input1)
        assertThat(firstReceipt.status).isEqualTo(ReceiptStatus.ACCEPTED)
        // Wrist input does not vibrate the phone.
        assertThat(haptics.calls).isEmpty()

        // Duplicate retry returns DUPLICATE without counting a second bead.
        val dupReceipt = controller.handlePracticeInput(input1)
        assertThat(dupReceipt.status).isEqualTo(ReceiptStatus.DUPLICATE)
        assertThat((controller.session.value?.runtime?.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(1)

        // Advance sequence to 3, then send an out-of-order unseen sequence 2.
        clock.advanceByMillis(1_000L)
        val input3 = input1.copy(eventId = "ev-3", sourceSequence = 3L)
        assertThat(controller.handlePracticeInput(input3).status).isEqualTo(ReceiptStatus.ACCEPTED)
        val outOfOrder = controller.handlePracticeInput(input1.copy(eventId = "ev-2", sourceSequence = 2L))
        assertThat(outOfOrder.status).isEqualTo(ReceiptStatus.REJECTED_OUT_OF_ORDER)

        // Stale count tap (> 2000 ms) cannot advance the stage.
        clock.advanceByMillis(1_000L)
        val staleCount = controller.handlePracticeInput(input1.copy(eventId = "ev-4", sourceSequence = 4L, ageMs = 2_500L))
        assertThat(staleCount.status).isEqualTo(ReceiptStatus.REJECTED_STALE)
        assertThat((controller.session.value?.runtime?.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(2)

        // Receipt ledger survives process death.
        val restored = controller(sequence(StageSpec.Count(5, milestoneEvery = 0, minIntervalMs = 500L)))
        restored.restoreIfNeeded()
        assertThat(restored.handlePracticeInput(input3).status).isEqualTo(ReceiptStatus.DUPLICATE)
    }

    @Test
    fun recordCountTap_saveFailure_rollsBackStateAndEmitsNoHaptic() = runTest {
        val controller = controller(sequence(StageSpec.Count(5, milestoneEvery = 0, minIntervalMs = 500L)))
        controller.start(SequenceId(1L))
        val sessionToken = requireNotNull(controller.session.value?.token)
        snapshots.failSaves = true

        assertThat(controller.recordCountTap()).isNull()
        assertThat(haptics.calls).isEmpty()
        assertThat((controller.session.value?.runtime?.cursor as RuntimeCursor.InStage).currentCount).isEqualTo(0)

        val receipt =
            controller.handlePracticeInput(
                PracticeInput(
                    practiceToken = sessionToken,
                    eventId = "ev-fail",
                    inputKind = PracticeInputKind.COUNT_TAP,
                    source = PracticeInputSource.PHONE_TOUCH,
                    sourceSequence = 1L,
                    sourceBootId = bootCount,
                ),
            )
        assertThat(receipt.status).isEqualTo(ReceiptStatus.SAVE_FAILED)
        assertThat(haptics.calls).isEmpty()
    }

    @Test
    fun finalization_isIdempotentAcrossRetriesByPracticeToken() = runTest {
        val controller = controller(sequence(StageSpec.Timed(1.minutes)))
        controller.start(SequenceId(1L))
        val sessionToken = token
        clock.advanceByMillis(60_000L)
        controller.onAlarm(sessionToken, 0)
        runCurrent()

        assertThat(logDao.logs).hasSize(1)
        assertThat(logDao.logs.single().practiceToken).isEqualTo(sessionToken)

        // Re-inserting with the same token returns the existing row without duplicating history.
        val dupId = logDao.insertIdempotent(logDao.logs.single())
        assertThat(dupId).isEqualTo(1L)
        assertThat(logDao.logs).hasSize(1)
    }
}
