package dev.zen.feature.sequences.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.BellCue
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.database.dao.SessionLogDao
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.core.datastore.ActiveSessionDataStore
import dev.zen.core.datastore.ActiveSessionSnapshot
import dev.zen.core.testing.FakeActivePracticeCoordinator
import dev.zen.core.testing.FakeBellPlayer
import dev.zen.core.testing.FakeClock
import dev.zen.core.testing.FakeHapticCuePlayer
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.MeditationSequence
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.Stage
import dev.zen.feature.sequences.domain.StageId
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.TapFeedback
import dev.zen.feature.sequences.testing.FakeSequenceRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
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

        override suspend fun get() = state.value

        override suspend fun save(snapshot: ActiveSessionSnapshot) {
            state.value = snapshot
        }

        override suspend fun clear() {
            state.value = null
        }
    }

    private class FakeLogDao : SessionLogDao {
        val logs = mutableListOf<SessionLogEntity>()

        override suspend fun insert(log: SessionLogEntity): Long {
            logs += log
            return logs.size.toLong()
        }

        override fun observeAll(): Flow<List<SessionLogEntity>> = emptyFlow()

        override suspend fun getById(id: Long) = logs.getOrNull(id.toInt() - 1)

        override suspend fun deleteById(id: Long) = Unit
    }

    private val clock = FakeClock(initialElapsedRealtimeMs = 1_000_000L, initialWallTimeMillis = 1_700_000_000_000L)
    private val alarms = FakeAlarms()
    private val snapshots = FakeSnapshots()
    private val logDao = FakeLogDao()
    private val bellPlayer = FakeBellPlayer()
    private val haptics = FakeHapticCuePlayer()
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

    private fun TestScope.controller(vararg sequences: MeditationSequence) = SessionControllerImpl(
        clock = clock,
        repository = FakeSequenceRepository(sequences.toList()),
        sessionLogDao = logDao,
        activeSessionDataStore = snapshots,
        alarms = alarms,
        bellPlayer = bellPlayer,
        haptics = haptics,
        settingsRepository = FakeSettingsRepository(),
        coordinator = coordinator,
        serviceLauncher = {
            serviceStarts++
            if (serviceThrows) throw IllegalStateException("ForegroundServiceStartNotAllowedException")
        },
        bootCountProvider = { bootCount },
        appScope = backgroundScope,
    )

    private val token: String get() = alarms.armed?.token.orEmpty()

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
    fun start_isRefusedWhileAnotherPracticeIsActive() = runTest {
        coordinator.setActive(ActivePracticeType.LIMINAL)
        val controller = controller(sequence(StageSpec.Timed(1.minutes)))
        assertThat(controller.start(SequenceId(1L))).isEqualTo(StartResult.BUSY)
        assertThat(controller.start(SequenceId(99L))).isEqualTo(StartResult.NOT_FOUND)
        assertThat(alarms.armed).isNull()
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

        assertThat(haptics.calls).containsExactly("bead")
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
}
