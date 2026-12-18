package dev.zen.feature.sequences.session

import android.util.Log
import dev.zen.core.audio.BellPlayer
import dev.zen.core.audio.GroundInterference
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.audio.PranicWavePlayer
import dev.zen.core.audio.SensoryArbiter
import dev.zen.core.audio.SensoryArbiterImpl
import dev.zen.core.audio.SensoryPriority
import dev.zen.core.audio.hapticSpanMs
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.BootCountProvider
import dev.zen.core.common.Clock
import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeInputKind
import dev.zen.core.common.PracticeInputSource
import dev.zen.core.common.PracticeReceipt
import dev.zen.core.common.ReceiptStatus
import dev.zen.core.database.dao.SessionLogDao
import dev.zen.core.database.entity.SessionLogEntity
import dev.zen.core.datastore.ActiveSessionDataStore
import dev.zen.core.datastore.ActiveSessionSnapshot
import dev.zen.core.datastore.SettingsRepository
import dev.zen.core.datastore.toBellPlayback
import dev.zen.feature.sequences.data.SequenceRepository
import dev.zen.feature.sequences.data.toCue
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.Bell
import dev.zen.feature.sequences.domain.GroundArm
import dev.zen.feature.sequences.domain.GroundSession
import dev.zen.feature.sequences.domain.RuntimeCursor
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SadhanaScaler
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
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import dev.zen.core.common.BuildConfig as Trials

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
    private val sensoryArbiter: SensoryArbiter,
) : SessionController {
    constructor(
        clock: Clock,
        repository: SequenceRepository,
        sessionLogDao: SessionLogDao,
        activeSessionDataStore: ActiveSessionDataStore,
        alarms: SessionAlarms,
        bellPlayer: BellPlayer,
        haptics: HapticCuePlayer,
        wavePlayer: PranicWavePlayer,
        settingsRepository: SettingsRepository,
        coordinator: ActivePracticeCoordinator,
        serviceLauncher: SessionServiceLauncher,
        bootCountProvider: BootCountProvider,
        appScope: CoroutineScope,
    ) : this(
        clock = clock,
        repository = repository,
        sessionLogDao = sessionLogDao,
        activeSessionDataStore = activeSessionDataStore,
        alarms = alarms,
        bellPlayer = bellPlayer,
        haptics = haptics,
        wavePlayer = wavePlayer,
        settingsRepository = settingsRepository,
        coordinator = coordinator,
        serviceLauncher = serviceLauncher,
        bootCountProvider = bootCountProvider,
        appScope = appScope,
        sensoryArbiter = SensoryArbiterImpl(haptics, clock),
    )

    private val mutex = Mutex()
    private val _session = MutableStateFlow<ActiveSession?>(null)
    override val session: StateFlow<ActiveSession?> = _session.asStateFlow()

    @Volatile private var bellJob: Job? = null

    /** Serializes Pranic Wave control. Separate from [mutex]; player calls return at once and are never awaited. */
    private val waveMutex = Mutex()

    /** The stage visit the wave belongs to; `running` is false while halted by a pause. Guarded by [waveMutex]. */
    private var waveState: WaveState? = null

    override suspend fun start(sequenceId: SequenceId, depth: SadhanaDepth) = begin(sequenceId, depth, null)

    override suspend fun startWithArrival(sequenceId: SequenceId, depth: SadhanaDepth, arrival: ArrivalPreludePlan) = begin(sequenceId, depth, arrival)

    override suspend fun startGround(id: SequenceId, depth: SadhanaDepth, arm: GroundArm) = begin(id, depth, null, arm)

    private suspend fun begin(sequenceId: SequenceId, depth: SadhanaDepth, arrival: ArrivalPreludePlan?, arm: GroundArm? = null): StartResult {
        val sequence = repository.getSequence(sequenceId) ?: return StartResult.NOT_FOUND
        // Saved before the editor capped it: unrolled, it would bloat every snapshot of the sit.
        if (sequence.playedStages > SequenceRules.PLAYED_STAGES_MAX) return StartResult.TOO_LONG
        val ground = arm?.let { GroundSession.create(SadhanaScaler.scale(sequence, depth), it) ?: return StartResult.GROUND_UNAVAILABLE }
        // A Start can beat the restore initializer in a fresh process: restore first, so a saved
        // sit is resumed (or logged as interrupted) rather than overwritten.
        if (_session.value == null) restoreIfNeeded()
        var bell: Bell? = null
        val started =
            mutex.withLock {
                if (_session.value?.runtime?.isFinished == false) return@withLock false
                if (!coordinator.tryAcquire(ActivePracticeType.SEQUENCE)) return@withLock false
                val tail = settingsRepository.settings.first().postBellAfterglow
                val caps = if (arrival == null && arm == null) {
                    dev.zen.feature.sequences.domain.RunPlan.take(sequenceId.value)
                } else {
                    emptyMap()
                }
                val transition = SessionTimeline.start(
                    sequence.toSessionPlan(depth, tailResonance = tail, roundCaps = caps),
                    clock.elapsedRealtime(),
                    clock.currentTimeMillis(),
                    arrival,
                )
                val persistedRuntime =
                    if (transition.bell != null) {
                        transition.runtime.copy(claimedOutputSeq = transition.runtime.transitionSeq)
                    } else {
                        transition.runtime
                    }
                if (!commit(UUID.randomUUID().toString(), persistedRuntime.copy(ground = ground))) {
                    coordinator.release(ActivePracticeType.SEQUENCE)
                    return@withLock false
                }
                bell = transition.bell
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
        sensoryArbiter.stopAll()
        val now = clock.elapsedRealtime()
        val changed = mutate { active -> SessionTimeline.pause(active.runtime, now) }
        if (changed) {
            sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = now) { it.milestoneTick() }
        }
        syncWave()
    }

    override suspend fun resume() {
        val now = clock.elapsedRealtime()
        var bell: Bell? = null
        val changed = mutate { active ->
            val step = SessionTimeline.resumeWithBoundary(active.runtime, now)
            bell = step.bell
            if (bell == null) step.runtime else step.runtime.copy(claimedOutputSeq = step.runtime.transitionSeq)
        }
        if (changed) {
            sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = now) { it.holdRamp() }
        }
        syncWave(beside = bell)
        if (changed) ring(bell)
    }

    override suspend fun groundEvent(token: String, transition: Int, at: Long, event: GroundEvent) {
        var bell: Bell? = null
        var feedback: TapFeedback? = null
        var requested = false
        val persisted = mutate { active ->
            val rt = active.runtime
            val g = rt.ground ?: return@mutate rt
            if (token != active.token || transition != rt.transitionSeq || g.listeningSince == null) return@mutate rt
            if (event == GroundEvent.SUSPEND) return@mutate rt.copy(ground = g.copy(suspended = true))
            if (event == GroundEvent.EXPIRE) return@mutate rt.copy(ground = g.checkpoint(rt, clock.elapsedRealtime()))
            val now = clock.elapsedRealtime()
            if (now - at !in 0..200L || at < g.listeningSince || GroundInterference.masked(now) || bellPlayer.isPlaying.value) return@mutate rt
            val step = SessionTimeline.groundPair(rt, now)
            if (step.runtime == rt) return@mutate rt
            feedback = step.feedback
            bell = step.bell
            requested = step.runtime.ground?.pendingBoundaryHold != null && !rt.isPaused
            if (bell == null) step.runtime else step.runtime.copy(claimedOutputSeq = step.runtime.transitionSeq)
        }
        if (!persisted || event != GroundEvent.PAIR) return
        sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = at) {
            when (feedback) {
                TapFeedback.Milestone -> it.milestoneTick()
                TapFeedback.Bead, TapFeedback.StageComplete -> it.beadTick()
                null -> if (requested) it.pausedCue() else it.armedReady()
            }
        }
        syncWave(beside = bell)
        ring(bell)
    }

    override suspend fun stopArrival() {
        var bell: Bell? = null
        val changed = mutate { active ->
            if (!active.runtime.arriving) return@mutate active.runtime
            wavePlayer.stop()
            val transition = SessionTimeline.skip(active.runtime, clock.elapsedRealtime())
            bell = transition.bell
            if (bell == null) transition.runtime else transition.runtime.copy(claimedOutputSeq = transition.runtime.transitionSeq)
        }
        if (changed) {
            syncWave(beside = bell)
            ring(bell)
        }
    }

    override suspend fun skip() {
        stopBell()
        haltWave(forget = true)
        sensoryArbiter.stopAll()
        var bell: Bell? = null
        val changed =
            mutate { active ->
                val transition = SessionTimeline.skip(active.runtime, clock.elapsedRealtime())
                bell = transition.bell
                if (transition.bell != null) {
                    transition.runtime.copy(claimedOutputSeq = transition.runtime.transitionSeq)
                } else {
                    transition.runtime
                }
            }
        if (!changed) return
        syncWave(beside = bell)
        ring(bell)
    }

    override suspend fun end() {
        stopBell()
        haltWave(forget = true)
        sensoryArbiter.stopAll()
        var bell: Bell? = null
        val changed =
            mutate { active ->
                val transition = SessionTimeline.end(active.runtime, clock.elapsedRealtime())
                bell = transition.bell
                transition.runtime
            }
        if (!changed) return
        syncWave()
        ring(bell)
    }

    override suspend fun recordCountTap(feelOnPhone: Boolean): TapFeedback? {
        val tapAt = clock.elapsedRealtime()
        var feedback: TapFeedback? = null
        var bell: Bell? = null
        val persisted =
            mutate { active ->
                val result = SessionTimeline.recordTap(active.runtime, tapAt)
                feedback = result.feedback
                bell = result.bell
                if (result.bell != null) {
                    result.runtime.copy(claimedOutputSeq = result.runtime.transitionSeq)
                } else {
                    result.runtime
                }
            }
        if (!persisted) return null
        // A wrist bead is ticked on the watch; only the stage's bell is shared.
        when (feedback) {
            TapFeedback.Bead ->
                if (feelOnPhone) {
                    sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = tapAt) { it.receipt() }
                }

            TapFeedback.Milestone ->
                if (feelOnPhone) {
                    sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = tapAt) { it.milestoneTick() }
                }

            TapFeedback.StageComplete -> {
                // The outgoing wave is stopped first: stopping it cancels the vibrator the bell's swell is on.
                syncWave(beside = bell)
                ring(bell)
            }

            null -> Unit
        }
        return feedback
    }

    override suspend fun handlePracticeInput(input: PracticeInput): PracticeReceipt {
        if (_session.value == null) restoreIfNeeded()
        val nowElapsed = clock.elapsedRealtime()
        var feedback: TapFeedback? = null
        var bell: Bell? = null
        val receipt =
            mutex.withLock {
                val active =
                    _session.value
                        ?: return@withLock PracticeReceipt(
                            practiceToken = input.practiceToken,
                            eventId = input.eventId,
                            source = input.source,
                            sourceSequence = input.sourceSequence,
                            status = ReceiptStatus.IGNORED,
                            detail = "NO_ACTIVE_SESSION",
                        )
                val stageInstanceId = currentStageInstanceId(active.runtime)
                active.runtime.receiptLedger.preflight(input, active.token, stageInstanceId)?.let { preflightReceipt ->
                    return@withLock preflightReceipt
                }
                if (input.inputKind != PracticeInputKind.COUNT_TAP) {
                    val ignored =
                        PracticeReceipt(
                            practiceToken = input.practiceToken,
                            eventId = input.eventId,
                            source = input.source,
                            sourceSequence = input.sourceSequence,
                            status = ReceiptStatus.IGNORED,
                            detail = "UNSUPPORTED_KIND",
                        )
                    val updatedRuntime = active.runtime.copy(receiptLedger = active.runtime.receiptLedger.record(input, ignored))
                    return@withLock if (commit(active.token, updatedRuntime)) ignored else ignored.copy(status = ReceiptStatus.SAVE_FAILED)
                }
                val result = SessionTimeline.recordTap(active.runtime, nowElapsed)
                feedback = result.feedback
                bell = result.bell
                val status = if (result.feedback != null) ReceiptStatus.ACCEPTED else ReceiptStatus.IGNORED
                val candidateReceipt =
                    PracticeReceipt(
                        practiceToken = input.practiceToken,
                        eventId = input.eventId,
                        source = input.source,
                        sourceSequence = input.sourceSequence,
                        status = status,
                        detail = result.feedback?.name,
                    )
                val updatedRuntime =
                    result.runtime.copy(
                        receiptLedger = result.runtime.receiptLedger.record(input, candidateReceipt),
                        claimedOutputSeq = if (result.bell != null) result.runtime.transitionSeq else result.runtime.claimedOutputSeq,
                    )
                if (!commit(active.token, updatedRuntime)) {
                    feedback = null
                    bell = null
                    return@withLock candidateReceipt.copy(status = ReceiptStatus.SAVE_FAILED, detail = "SAVE_FAILED")
                }
                candidateReceipt
            }
        if (receipt.status == ReceiptStatus.ACCEPTED) {
            val feelOnPhone = input.source != PracticeInputSource.WRIST
            when (feedback) {
                TapFeedback.Bead ->
                    if (feelOnPhone) {
                        sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = nowElapsed) { it.receipt() }
                    }

                TapFeedback.Milestone ->
                    if (feelOnPhone) {
                        sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = nowElapsed) { it.milestoneTick() }
                    }

                TapFeedback.StageComplete -> {
                    syncWave(beside = bell)
                    ring(bell)
                }

                null -> Unit
            }
        }
        return receipt
    }

    override suspend fun onAlarm(token: String, sequenceNumber: Int) {
        if (_session.value == null) restoreIfNeeded()
        var bell: Bell? = null
        var waveBead: TapFeedback? = null
        var waveHaptics = false
        val alarmAt = clock.elapsedRealtime()
        val handled =
            mutex.withLock {
                val active = _session.value ?: return@withLock false
                if (active.token != token || active.runtime.transitionSeq != sequenceNumber || active.runtime.isFinished) {
                    return@withLock false
                }
                val transition = SessionTimeline.advanceDueTransitions(active.runtime, alarmAt)
                // The wave now on the actuator decides, after any stage change (e.g. an alarm late from Doze).
                waveHaptics = SessionTimeline.activeWave(transition.runtime)?.modality?.let { it != WaveModality.HARMONIC_AUDIO } ?: false
                bell = transition.bell
                waveBead = transition.feedback
                val runtimeToPersist =
                    if (transition.bell != null) {
                        transition.runtime.copy(claimedOutputSeq = transition.runtime.transitionSeq)
                    } else {
                        transition.runtime
                    }
                // Commit even when nothing was due (an early delivery): this re-arms the alarm.
                commit(token, runtimeToPersist)
            }
        if (!handled) return
        startService()
        // The outgoing wave is stopped first: stopping it cancels the vibrator the bell's swell is on.
        syncWave(beside = bell)
        ring(bell)
        // A wave-counted bead is felt as a tick, unless the wave's own swell or a transition bell is on the actuator.
        if (!waveHaptics && bell == null) {
            when (waveBead) {
                TapFeedback.Bead ->
                    sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = alarmAt) { it.beadTick() }

                TapFeedback.Milestone ->
                    sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = alarmAt) { it.milestoneTick() }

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
                if (runtime?.isFinished == true) {
                    val saved =
                        log(
                            token = snapshot.token,
                            runtime = runtime,
                            outcome = runtime.outcome ?: SessionOutcome.COMPLETED,
                            endedWall = snapshot.savedAtWallMs,
                            meditatedMs = runtime.accumulatedMeditatedMs,
                        )
                    if (saved) activeSessionDataStore.clear()
                    alarms.cancel()
                    coordinator.release(ActivePracticeType.SEQUENCE)
                    return@withLock false
                }
                val nowWall = clock.currentTimeMillis()
                val stale =
                    runtime == null ||
                        snapshot.bootCount != bootCountProvider.bootCount() ||
                        nowWall > (snapshot.plannedEndWallMs ?: (snapshot.savedAtWallMs + OPEN_ENDED_STALE_MS)) + STALE_GRACE_MS
                if (stale) {
                    val saved =
                        if (runtime != null) {
                            log(
                                token = snapshot.token,
                                runtime = runtime,
                                outcome = SessionOutcome.INTERRUPTED,
                                endedWall = snapshot.savedAtWallMs,
                                meditatedMs = runtime.accumulatedMeditatedMs,
                            )
                        } else {
                            true
                        }
                    if (saved) activeSessionDataStore.clear()
                    alarms.cancel()
                    coordinator.release(ActivePracticeType.SEQUENCE)
                    return@withLock false
                }
                // A night holds the claim: nothing runs beside it, and the sit stays on disk.
                if (!coordinator.tryAcquire(ActivePracticeType.SEQUENCE)) return@withLock false
                // Do not advance here: an overdue boundary re-arms in the past and fires at once,
                // so onAlarm (not restore) rings its bell exactly once.
                commit(snapshot.token, runtime)
            }
        if (restored) {
            startService()
            syncWave()
        }
    }

    override fun dismissFinished() {
        _session.compareAndSet(_session.value?.takeIf { it.runtime.isFinished }, null)
    }

    /** Applies [transform] under the mutex and commits; returns whether the runtime changed and saved durably. */
    private suspend fun mutate(transform: (ActiveSession) -> SessionRuntime): Boolean = mutex.withLock {
        val active = _session.value ?: return@withLock false
        if (active.runtime.isFinished) return@withLock false
        val next = transform(active)
        if (next == active.runtime) return@withLock false
        commit(active.token, next)
    }

    /** Publishes [runtime] and makes it durable: next alarm + snapshot, or idempotent log + cleanup when finished. */
    private suspend fun commit(token: String, next: SessionRuntime): Boolean {
        val runtime = next.ground?.let { next.copy(ground = it.checkpoint(next, clock.elapsedRealtime())) } ?: next
        val previous = _session.value
        _session.value = ActiveSession(token, runtime)
        if (runtime.isFinished) {
            alarms.cancel()
            val saved =
                log(
                    token = token,
                    runtime = runtime,
                    outcome = runtime.outcome ?: SessionOutcome.COMPLETED,
                    endedWall = clock.currentTimeMillis(),
                    meditatedMs = runtime.accumulatedMeditatedMs,
                )
            if (saved) {
                runCatching { activeSessionDataStore.clear() }
                    .onFailure { Log.w(TAG, "Could not clear active session snapshot after Room commit", it) }
            }
            coordinator.release(ActivePracticeType.SEQUENCE)
            return saved || runtime.ground == null
        }
        val boundary = SessionTimeline.nextBoundary(runtime)
        val nowWall = clock.currentTimeMillis()
        val persisted =
            try {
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
                true
            } catch (e: IOException) {
                Log.e(TAG, "Could not persist active session snapshot; rolling back", e)
                _session.value = previous
                false
            }
        if (!persisted) return false
        if (boundary != null) alarms.schedule(token, runtime.transitionSeq, boundary.atElapsed) else alarms.cancel()
        return true
    }

    /** Known end for all-Timed remainders; `null` once a Count or OpenHorizon stage lies ahead (open-ended). */
    private fun plannedEndWall(runtime: SessionRuntime, nowWall: Long): Long? {
        if (runtime.isPaused) return null
        val cursor = runtime.cursor
        val firstIndex = (cursor as? RuntimeCursor.InStage)?.index ?: 0
        val remaining = runtime.plan.stages.drop(firstIndex)
        if (remaining.any { it.spec !is StageSpec.Timed }) return null
        val active = SessionTimeline.activeElapsedInCursor(runtime, clock.elapsedRealtime())
        val prepLeft = if (cursor == RuntimeCursor.Preparing) runtime.plan.prepMs - active + (if (runtime.arriving) ArrivalPreludePlan.DURATION else 0L) else 0L
        val stagesMs = remaining.sumOf { (it.spec as StageSpec.Timed).duration.inWholeMilliseconds }
        val consumed = if (cursor is RuntimeCursor.InStage) active else 0L
        return nowWall + prepLeft + stagesMs - consumed
    }

    private suspend fun log(
        token: String,
        runtime: SessionRuntime,
        outcome: SessionOutcome,
        endedWall: Long,
        meditatedMs: Long,
    ): Boolean = runCatching {
        sessionLogDao.finish(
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
                practiceToken = token,
                cadenceDeciseconds = runtime.beadGapsDs.takeIf { it.size >= 7 }?.let { dev.zen.core.common.CadenceDrift.pack(it) },
            ),
            runtime.resonance?.encode(),
            runtime.arrival?.retained?.aggregate("$token:before", "BEFORE"),
        )
        true
    }.onFailure { Log.e(TAG, "Could not log session", it) }.getOrDefault(false)

    private fun currentStageInstanceId(runtime: SessionRuntime): String? {
        val inStage = runtime.cursor as? RuntimeCursor.InStage ?: return null
        return "${inStage.index}:${runtime.plan.stages.getOrNull(inStage.index)?.id?.value ?: 0L}"
    }

    /** Outside the mutex; a cold background start may be refused and the next alarm attaches it. */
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
        val startedAt = clock.elapsedRealtime()
        GroundInterference.mark(startedAt, 300)
        bellJob =
            appScope.launch {
                val playback = settingsRepository.settings.first().toBellPlayback()
                val cue = bell.toCue()
                val hapticSpan = cue.hapticSpanMs(playback)
                if (hapticSpan > 0L) {
                    sensoryArbiter.request(SensoryPriority.STAGE_BOUNDARY, createdAtElapsed = startedAt, durationMs = hapticSpan) {}
                }
                bellPlayer.play(cue, playback)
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
            if (active == null || runtime == null || runtime.isFinished || wave == null || (cursor == null && !runtime.arriving)) {
                if (waveState != null) wavePlayer.stop()
                waveState = null
                return@withLock
            }
            val key = WaveKey(active.token, cursor?.index ?: -1)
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
            val bellId = cursor?.let { runtime.plan.endBellFor(it.index).soundId }
            val locked = if (Trials.HARMONIC && wave.harmonicLock && bellId != null) {
                dev.zen.core.audio.HarmonicLock.nearest(dev.zen.core.audio.BellCatalog.fundamentalHz(bellId))
            } else {
                null
            }
            val cue = wave.toCue().copy(
                limitMs = if (runtime.arriving) ArrivalPreludePlan.DURATION else null,
                lockedCarrierHz = locked,
            )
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
