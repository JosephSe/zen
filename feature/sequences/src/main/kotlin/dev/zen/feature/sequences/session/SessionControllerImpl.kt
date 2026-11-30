package dev.zen.feature.sequences.session

import android.util.Log
import dev.zen.core.audio.BellPlayer
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.BootCountProvider
import dev.zen.core.common.Clock
import dev.zen.core.database.dao.SessionLogDao
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.core.datastore.ActiveSessionDataStore
import dev.zen.core.datastore.ActiveSessionSnapshot
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.toBellPlayback
import dev.zen.feature.sequences.data.SequenceRepository
import dev.zen.feature.sequences.data.toCue
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.TapFeedback
import dev.zen.feature.sequences.domain.toSessionPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class SessionControllerImpl
@Inject
constructor(
    private val clock: Clock,
    private val repository: SequenceRepository,
    private val sessionLogDao: SessionLogDao,
    private val activeSessionDataStore: ActiveSessionDataStore,
    private val alarms: SessionAlarms,
    private val bellPlayer: BellPlayer,
    private val haptics: HapticCuePlayer,
    private val settingsRepository: SettingsRepository,
    private val coordinator: ActivePracticeCoordinator,
    private val serviceLauncher: SessionServiceLauncher,
    private val bootCountProvider: BootCountProvider,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : SessionController {
    private val mutex = Mutex()
    private val _session = MutableStateFlow<ActiveSession?>(null)
    override val session: StateFlow<ActiveSession?> = _session.asStateFlow()

    @Volatile private var bellJob: Job? = null

    override suspend fun start(sequenceId: SequenceId): StartResult {
        val sequence = repository.getSequence(sequenceId) ?: return StartResult.NOT_FOUND
        var bell: Bell? = null
        val started =
            mutex.withLock {
                if (_session.value?.runtime?.isFinished == false) return@withLock false
                if (!coordinator.tryAcquire(ActivePracticeType.SEQUENCE)) return@withLock false
                val transition = SessionTimeline.start(sequence.toSessionPlan(), clock.elapsedRealtime(), clock.currentTimeMillis())
                bell = transition.bell
                commit(UUID.randomUUID().toString(), transition.runtime)
                true
            }
        if (!started) return StartResult.BUSY
        startService()
        ring(bell)
        return StartResult.STARTED
    }

    override suspend fun pause() {
        stopBell()
        val changed = mutate { active -> SessionTimeline.pause(active.runtime, clock.elapsedRealtime()) }
        if (changed) haptics.milestoneTick()
    }

    override suspend fun resume() {
        val changed = mutate { active -> SessionTimeline.resume(active.runtime, clock.elapsedRealtime()) }
        if (changed) haptics.holdRamp()
    }

    override suspend fun skip() {
        stopBell()
        var bell: Bell? = null
        mutate { active ->
            SessionTimeline.skip(active.runtime, clock.elapsedRealtime()).also { bell = it.bell }.runtime
        }
        ring(bell)
    }

    override suspend fun end() {
        stopBell()
        var bell: Bell? = null
        mutate { active ->
            SessionTimeline.end(active.runtime, clock.elapsedRealtime()).also { bell = it.bell }.runtime
        }
        ring(bell)
    }

    override suspend fun recordCountTap(): TapFeedback? {
        var feedback: TapFeedback? = null
        var bell: Bell? = null
        mutate { active ->
            val result = SessionTimeline.recordTap(active.runtime, clock.elapsedRealtime())
            feedback = result.feedback
            bell = result.bell
            result.runtime
        }
        when (feedback) {
            TapFeedback.Bead -> haptics.beadTick()
            TapFeedback.Milestone -> haptics.milestoneTick()
            TapFeedback.StageComplete -> ring(bell)
            null -> Unit
        }
        return feedback
    }

    override suspend fun onAlarm(token: String, sequenceNumber: Int) {
        if (_session.value == null) restoreIfNeeded()
        var bell: Bell? = null
        val handled =
            mutex.withLock {
                val active = _session.value ?: return@withLock false
                if (active.token != token || active.runtime.transitionSeq != sequenceNumber || active.runtime.isFinished) {
                    return@withLock false
                }
                val transition = SessionTimeline.advanceDueTransitions(active.runtime, clock.elapsedRealtime())
                bell = transition.bell
                // Commit even when nothing was due (an early delivery): this re-arms the alarm.
                commit(token, transition.runtime)
                true
            }
        if (!handled) return
        startService()
        ring(bell)
    }

    override suspend fun restoreIfNeeded() {
        val restored =
            mutex.withLock {
                if (_session.value != null) return@withLock false
                val snapshot = activeSessionDataStore.get() ?: return@withLock false
                val runtime = SessionRuntimeCodec.decode(snapshot.payloadJson)
                val nowWall = clock.currentTimeMillis()
                val stale =
                    runtime == null ||
                        snapshot.bootCount != bootCountProvider.bootCount() ||
                        nowWall > (snapshot.plannedEndWallMs ?: (snapshot.savedAtWallMs + OPEN_ENDED_STALE_MS)) + STALE_GRACE_MS
                if (stale) {
                    if (runtime != null) log(runtime, SessionOutcome.INTERRUPTED, endedWall = snapshot.savedAtWallMs, meditatedMs = runtime.accumulatedMeditatedMs)
                    activeSessionDataStore.clear()
                    alarms.cancel()
                    coordinator.release(ActivePracticeType.SEQUENCE)
                    return@withLock false
                }
                coordinator.tryAcquire(ActivePracticeType.SEQUENCE)
                // Do not advance here: an overdue boundary re-arms in the past and fires at once,
                // so onAlarm (not restore) rings its bell exactly once.
                commit(snapshot.token, runtime)
                true
            }
        if (restored) startService()
    }

    override fun dismissFinished() {
        _session.compareAndSet(_session.value?.takeIf { it.runtime.isFinished }, null)
    }

    /** Applies [transform] under the mutex and commits; returns whether the runtime changed. */
    private suspend fun mutate(transform: (ActiveSession) -> SessionRuntime): Boolean = mutex.withLock {
        val active = _session.value ?: return@withLock false
        if (active.runtime.isFinished) return@withLock false
        val next = transform(active)
        if (next == active.runtime) return@withLock false
        commit(active.token, next)
        true
    }

    /** Publishes [runtime] and makes it durable: next alarm + snapshot, or log + cleanup when finished. */
    private suspend fun commit(token: String, runtime: SessionRuntime) {
        _session.value = ActiveSession(token, runtime)
        if (runtime.isFinished) {
            alarms.cancel()
            log(runtime, runtime.outcome ?: SessionOutcome.COMPLETED, endedWall = clock.currentTimeMillis(), meditatedMs = runtime.accumulatedMeditatedMs)
            activeSessionDataStore.clear()
            coordinator.release(ActivePracticeType.SEQUENCE)
            return
        }
        val boundary = SessionTimeline.nextBoundary(runtime)
        if (boundary != null) alarms.schedule(token, runtime.transitionSeq, boundary.atElapsed) else alarms.cancel()
        val nowWall = clock.currentTimeMillis()
        activeSessionDataStore.save(
            ActiveSessionSnapshot(
                token = token,
                sequenceId = runtime.plan.sequenceId.value,
                sequenceName = runtime.plan.sequenceName,
                bootCount = bootCountProvider.bootCount(),
                savedAtWallMs = nowWall,
                plannedEndWallMs = plannedEndWall(runtime, nowWall),
                payloadJson = SessionRuntimeCodec.encode(runtime),
            ),
        )
    }

    /** Known end for all-Timed remainders; `null` once a Count or OpenHorizon stage lies ahead (open-ended). */
    private fun plannedEndWall(runtime: SessionRuntime, nowWall: Long): Long? {
        if (runtime.isPaused) return null
        val cursor = runtime.cursor
        val firstIndex = (cursor as? RuntimeCursor.InStage)?.index ?: 0
        val remaining = runtime.plan.stages.drop(firstIndex)
        if (remaining.any { it.spec !is StageSpec.Timed }) return null
        val active = SessionTimeline.activeElapsedInCursor(runtime, clock.elapsedRealtime())
        val prepLeft = if (cursor == RuntimeCursor.Preparing) runtime.plan.prepMs - active else 0L
        val stagesMs = remaining.sumOf { (it.spec as StageSpec.Timed).duration.inWholeMilliseconds }
        val consumed = if (cursor is RuntimeCursor.InStage) active else 0L
        return nowWall + prepLeft + stagesMs - consumed
    }

    private suspend fun log(runtime: SessionRuntime, outcome: SessionOutcome, endedWall: Long, meditatedMs: Long) {
        runCatching {
            sessionLogDao.insert(
                SessionLogEntity(
                    sequenceId = runtime.plan.sequenceId.value.takeIf { it > 0L },
                    sequenceName = runtime.plan.sequenceName,
                    startedAt = runtime.startedWall,
                    endedAt = endedWall,
                    plannedSeconds = (runtime.plan.plannedMs / 1_000L).toInt(),
                    meditatedSeconds = (meditatedMs / 1_000.0).roundToInt(),
                    stagesPlanned = runtime.plan.stages.size,
                    stagesCompleted = runtime.completedStages.size,
                    stagesSkipped = runtime.skippedStages.size,
                    totalBreathsCounted = runtime.totalBreathsCounted,
                    outcome = outcome.name,
                    stagesJson = SessionRuntimeCodec.encodeStageOutcomes(runtime),
                ),
            )
        }.onFailure { Log.e(TAG, "Could not log session", it) }
    }

    /** Outside the mutex; a cold background start may be refused and the next alarm/activity attaches it. */
    private fun startService() {
        try {
            serviceLauncher.start()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Foreground service start deferred", e)
        }
    }

    /** Fire-and-forget on the application scope; never awaited by callers (plan §6.2.1). */
    private fun ring(bell: Bell?) {
        if (bell == null) return
        bellJob =
            appScope.launch {
                bellPlayer.play(bell.toCue(), settingsRepository.settings.first().toBellPlayback())
            }
    }

    private fun stopBell() {
        bellJob?.cancel()
        bellPlayer.stop()
    }

    private companion object {
        const val TAG = "ZenSession"
        const val STALE_GRACE_MS = 60 * 60 * 1_000L
        const val OPEN_ENDED_STALE_MS = 12 * 60 * 60 * 1_000L
    }
}
