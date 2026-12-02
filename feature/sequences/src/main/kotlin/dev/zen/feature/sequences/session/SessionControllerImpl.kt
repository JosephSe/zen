package dev.zen.feature.sequences.session

import android.util.Log
import dev.zen.core.audio.BellPlayer
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.audio.PranicWavePlayer
import dev.zen.core.audio.hapticSpanMs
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
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.domain.SessionOutcome
import dev.zen.feature.sequences.domain.SessionRuntime
import dev.zen.feature.sequences.domain.SessionTimeline
import dev.zen.feature.sequences.domain.StageSpec
import dev.zen.feature.sequences.domain.TapFeedback
import dev.zen.feature.sequences.domain.WaveModality
import dev.zen.feature.sequences.domain.loggedSeconds
import dev.zen.feature.sequences.domain.playedStages
import dev.zen.feature.sequences.domain.toCue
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
    private val wavePlayer: PranicWavePlayer,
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

    /** Serializes Pranic Wave control. Separate from [mutex]; player calls return at once and are never awaited. */
    private val waveMutex = Mutex()

    /** The stage visit the wave belongs to; `running` is false while halted by a pause. Guarded by [waveMutex]. */
    private var waveState: WaveState? = null

    override suspend fun start(sequenceId: SequenceId, depth: SadhanaDepth): StartResult {
        val sequence = repository.getSequence(sequenceId) ?: return StartResult.NOT_FOUND
        // Saved before the editor capped it: unrolled, it would bloat every snapshot of the sit.
        if (sequence.playedStages > SequenceRules.PLAYED_STAGES_MAX) return StartResult.TOO_LONG
        // A Start can beat the restore initializer in a fresh process: restore first, so a saved
        // sit is resumed (or logged as interrupted) rather than overwritten.
        if (_session.value == null) restoreIfNeeded()
        var bell: Bell? = null
        val started =
            mutex.withLock {
                if (_session.value?.runtime?.isFinished == false) return@withLock false
                if (!coordinator.tryAcquire(ActivePracticeType.SEQUENCE)) return@withLock false
                val transition = SessionTimeline.start(sequence.toSessionPlan(depth), clock.elapsedRealtime(), clock.currentTimeMillis())
                bell = transition.bell
                commit(UUID.randomUUID().toString(), transition.runtime)
                true
            }
        if (!started) return StartResult.BUSY
        startService()
        syncWave(beside = bell)
        ring(bell)
        return StartResult.STARTED
    }

    override suspend fun pause() {
        stopBell()
        haltWave(forget = false)
        val changed = mutate { active -> SessionTimeline.pause(active.runtime, clock.elapsedRealtime()) }
        if (changed) haptics.milestoneTick()
        syncWave()
    }

    override suspend fun resume() {
        val changed = mutate { active -> SessionTimeline.resume(active.runtime, clock.elapsedRealtime()) }
        if (changed) haptics.holdRamp()
        syncWave()
    }

    override suspend fun skip() {
        stopBell()
        haltWave(forget = true)
        var bell: Bell? = null
        mutate { active ->
            SessionTimeline.skip(active.runtime, clock.elapsedRealtime()).also { bell = it.bell }.runtime
        }
        syncWave(beside = bell)
        ring(bell)
    }

    override suspend fun end() {
        stopBell()
        haltWave(forget = true)
        var bell: Bell? = null
        mutate { active ->
            SessionTimeline.end(active.runtime, clock.elapsedRealtime()).also { bell = it.bell }.runtime
        }
        syncWave()
        ring(bell)
    }

    override suspend fun recordCountTap(feelOnPhone: Boolean): TapFeedback? {
        var feedback: TapFeedback? = null
        var bell: Bell? = null
        mutate { active ->
            val result = SessionTimeline.recordTap(active.runtime, clock.elapsedRealtime())
            feedback = result.feedback
            bell = result.bell
            result.runtime
        }
        // A wrist bead is ticked on the watch; only the stage's bell is shared.
        when (feedback) {
            TapFeedback.Bead -> if (feelOnPhone) haptics.beadTick()

            TapFeedback.Milestone -> if (feelOnPhone) haptics.milestoneTick()

            TapFeedback.StageComplete -> {
                // The outgoing wave is stopped first: stopping it cancels the vibrator the bell's swell is on.
                syncWave(beside = bell)
                ring(bell)
            }

            null -> Unit
        }
        return feedback
    }

    override suspend fun onAlarm(token: String, sequenceNumber: Int) {
        if (_session.value == null) restoreIfNeeded()
        var bell: Bell? = null
        var waveBead: TapFeedback? = null
        var waveHaptics = false
        val handled =
            mutex.withLock {
                val active = _session.value ?: return@withLock false
                if (active.token != token || active.runtime.transitionSeq != sequenceNumber || active.runtime.isFinished) {
                    return@withLock false
                }
                val transition = SessionTimeline.advanceDueTransitions(active.runtime, clock.elapsedRealtime())
                // The wave now on the actuator decides, after any stage change (e.g. an alarm late from Doze).
                waveHaptics = SessionTimeline.activeWave(transition.runtime)?.modality?.let { it != WaveModality.HARMONIC_AUDIO } ?: false
                bell = transition.bell
                waveBead = transition.feedback
                // Commit even when nothing was due (an early delivery): this re-arms the alarm.
                commit(token, transition.runtime)
                true
            }
        if (!handled) return
        startService()
        // The outgoing wave is stopped first: stopping it cancels the vibrator the bell's swell is on.
        syncWave(beside = bell)
        ring(bell)
        // A wave-counted bead is felt as a tick, unless the wave's own swell or a transition bell is on the actuator.
        if (!waveHaptics && bell == null) {
            when (waveBead) {
                TapFeedback.Bead -> haptics.beadTick()
                TapFeedback.Milestone -> haptics.milestoneTick()
                TapFeedback.StageComplete, null -> Unit
            }
        }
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
                // A night holds the claim: nothing runs beside it, and the sit stays on disk.
                if (!coordinator.tryAcquire(ActivePracticeType.SEQUENCE)) return@withLock false
                // Do not advance here: an overdue boundary re-arms in the past and fires at once,
                // so onAlarm (not restore) rings its bell exactly once.
                commit(snapshot.token, runtime)
                true
            }
        if (restored) {
            startService()
            syncWave()
        }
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
                    meditatedSeconds = loggedSeconds(meditatedMs),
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

    /** Silences the wave at once (before Pause/Skip/End is even applied); [forget] drops it so a new stage starts fresh. */
    private suspend fun haltWave(forget: Boolean) {
        waveMutex.withLock {
            val state = waveState ?: return@withLock
            if (forget) {
                wavePlayer.stop()
                waveState = null
            } else if (state.running) {
                wavePlayer.pause()
                waveState = state.copy(running = false)
            }
        }
    }

    /**
     * Makes the Pranic Wave match the committed session: playing the current stage's wave from its
     * active stage time, halted while paused, silent elsewhere. Runs after every transition,
     * outside [mutex]; player calls only signal its own thread. A wave starting [beside] a bell keeps
     * its haptics off the vibrator until the bell's have played.
     */
    private suspend fun syncWave(beside: Bell? = null) {
        waveMutex.withLock {
            val active = _session.value
            val runtime = active?.runtime
            val wave = runtime?.let { SessionTimeline.activeWave(it) }
            val cursor = runtime?.cursor as? RuntimeCursor.InStage
            if (active == null || runtime == null || runtime.isFinished || wave == null || cursor == null) {
                if (waveState != null) wavePlayer.stop()
                waveState = null
                return@withLock
            }
            val key = WaveKey(active.token, cursor.index)
            val state = waveState
            if (state != null && state.key != key) {
                wavePlayer.stop()
                waveState = null
            }
            if (runtime.isPaused) {
                if (waveState?.running == true) wavePlayer.pause()
                waveState = WaveState(key, running = false)
                return@withLock
            }
            if (waveState?.running == true) return@withLock
            val playback = settingsRepository.settings.first().toBellPlayback()
            val cue = wave.toCue()
            val hapticsAfterMs = if (cue.haptics) beside?.toCue()?.hapticSpanMs(playback) ?: 0L else 0L
            // Restart at the exact active stage time so the tone and autoCountFromWave never drift apart.
            wavePlayer.start(cue, playback, SessionTimeline.activeElapsedInCursor(runtime, clock.elapsedRealtime()), hapticsAfterMs)
            waveState = WaveState(key, running = true)
        }
    }

    /** One visit of one stage in one sit; stages never repeat within a sit. */
    private data class WaveKey(
        val token: String,
        val stageIndex: Int,
    )

    private data class WaveState(
        val key: WaveKey,
        val running: Boolean,
    )

    private companion object {
        const val TAG = "ZenSession"
        const val STALE_GRACE_MS = 60 * 60 * 1_000L
        const val OPEN_ENDED_STALE_MS = 12 * 60 * 60 * 1_000L
    }
}
