package dev.zen.feature.liminal.session

import android.util.Log
import dev.zen.core.audio.BellCatalog
import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.audio.BellPlayer
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.BootCountProvider
import dev.zen.core.common.Clock
import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import dev.zen.core.datastore.ActiveLiminalDataStore
import dev.zen.core.datastore.ActiveLiminalSnapshot
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.GateDecision
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightRuntime
import dev.zen.feature.liminal.domain.NightTapKind
import dev.zen.feature.liminal.domain.PlannedCue
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LiminalControllerImpl
@Inject
constructor(
    private val clock: Clock,
    private val liminalDao: LiminalDao,
    private val snapshots: ActiveLiminalDataStore,
    private val alarms: LiminalAlarms,
    private val bellPlayer: BellPlayer,
    private val haptics: HapticCuePlayer,
    private val coordinator: ActivePracticeCoordinator,
    private val serviceLauncher: LiminalServiceLauncher,
    private val bootCountProvider: BootCountProvider,
    private val gates: RemGates,
) : LiminalController {
    private val mutex = Mutex()
    private val _night = MutableStateFlow<ActiveNight?>(null)
    override val night: StateFlow<ActiveNight?> = _night.asStateFlow()

    @Volatile private var cueJob: Job? = null

    override suspend fun start(config: LiminalConfig): NightStartResult {
        val started =
            mutex.withLock {
                if (_night.value?.runtime?.isFinished == false) return@withLock false
                if (!coordinator.tryAcquire(ActivePracticeType.LIMINAL)) return@withLock false
                commit(UUID.randomUUID().toString(), LiminalTimeline.start(config, clock.elapsedRealtime(), clock.currentTimeMillis()))
                true
            }
        if (!started) return NightStartResult.BUSY
        startService()
        return NightStartResult.STARTED
    }

    override suspend fun tap(): NightTapKind {
        val kind =
            mutex.withLock {
                val active = _night.value ?: return@withLock NightTapKind.IGNORED
                val result = LiminalTimeline.tap(active.runtime, clock.elapsedRealtime())
                if (result.kind != NightTapKind.IGNORED) commit(active.token, result.runtime)
                result.kind
            }
        when (kind) {
            NightTapKind.BOOKMARKED -> haptics.beadTick()

            NightTapKind.WAKE_ACKNOWLEDGED -> {
                stopCue()
                haptics.milestoneTick()
            }

            NightTapKind.IGNORED -> Unit
        }
        return kind
    }

    override suspend fun end() {
        stopCue()
        mutex.withLock {
            val active = _night.value ?: return@withLock
            if (active.runtime.isFinished) return@withLock
            commit(active.token, LiminalTimeline.end(active.runtime, clock.elapsedRealtime()))
        }
    }

    override suspend fun onAlarm(token: String, sequenceNumber: Int) {
        if (_night.value == null) restoreIfNeeded()
        var cue: PlannedCue? = null
        var profile: AcousticProfile? = null
        val handled =
            mutex.withLock {
                val active = _night.value ?: return@withLock false
                if (active.token != token || active.runtime.transitionSeq != sequenceNumber || active.runtime.isFinished) {
                    return@withLock false
                }
                var transition = LiminalTimeline.advanceDue(active.runtime, clock.elapsedRealtime())
                val due = transition.cue
                if (due != null && LiminalTimeline.isGated(transition.runtime, due)) {
                    // First pulse of a window: ask the stillness gate (it stops its sensor first).
                    val decision = gates.forPlacement(transition.runtime.config.placementMode).evaluateBeforeCue()
                    if (decision is GateDecision.Defer) transition = LiminalTimeline.defer(transition, decision.by)
                }
                cue = transition.cue
                profile = transition.runtime.config.profile
                // Commit even when nothing was due (an early delivery): this re-arms the alarm.
                commit(token, transition.runtime)
                true
            }
        if (!handled) return
        startService()
        val due = cue
        val playback = profile
        if (due != null && playback != null) ring(due, playback)
    }

    override suspend fun restoreIfNeeded() {
        val restored =
            mutex.withLock {
                if (_night.value != null) return@withLock false
                val snapshot = snapshots.get() ?: return@withLock false
                val runtime = NightRuntimeCodec.decode(snapshot.payloadJson)
                val nowWall = clock.currentTimeMillis()
                val stale =
                    runtime == null ||
                        snapshot.bootCount != bootCountProvider.bootCount() ||
                        nowWall > (snapshot.plannedEndWallMs ?: (snapshot.savedAtWallMs + OPEN_ENDED_STALE_MS)) + STALE_GRACE_MS
                if (stale) {
                    // elapsedRealtime from another boot is meaningless: close the night at its last save.
                    if (runtime != null) {
                        log(LiminalTimeline.end(runtime, runtime.startedElapsed, NightOutcome.INTERRUPTED), endedWall = snapshot.savedAtWallMs)
                    }
                    snapshots.clear()
                    alarms.cancel()
                    coordinator.release(ActivePracticeType.LIMINAL)
                    return@withLock false
                }
                coordinator.tryAcquire(ActivePracticeType.LIMINAL)
                // Do not advance here: an overdue boundary re-arms in the past and fires at once,
                // so onAlarm (not restore) rings its cue exactly once.
                commit(snapshot.token, runtime)
                true
            }
        if (restored) startService()
    }

    override fun dismissFinished() {
        _night.compareAndSet(_night.value?.takeIf { it.runtime.isFinished }, null)
    }

    /** Publishes [runtime] and makes it durable: next alarm + snapshot, or log + cleanup when finished. */
    private suspend fun commit(token: String, runtime: NightRuntime) {
        _night.value = ActiveNight(token, runtime)
        syncSampling(runtime)
        if (runtime.isFinished) {
            alarms.cancel()
            log(runtime, endedWall = runtime.wallTimeOf(runtime.endedElapsed ?: clock.elapsedRealtime()))
            snapshots.clear()
            coordinator.release(ActivePracticeType.LIMINAL)
            return
        }
        val next = LiminalTimeline.nextBoundaryAt(runtime)
        if (next != null) alarms.schedule(token, runtime.transitionSeq, next) else alarms.cancel()
        snapshots.save(
            ActiveLiminalSnapshot(
                token = token,
                bootCount = bootCountProvider.bootCount(),
                savedAtWallMs = clock.currentTimeMillis(),
                plannedEndWallMs = runtime.endsAtElapsed?.let(runtime::wallTimeOf),
                payloadJson = NightRuntimeCodec.encode(runtime),
            ),
        )
    }

    private suspend fun log(runtime: NightRuntime, endedWall: Long) {
        val config = runtime.config
        runCatching {
            liminalDao.insertSessionWithEvents(
                LiminalSessionEntity(
                    mode = config.mode.name,
                    placementMode = config.placementMode.name,
                    profileName = config.profile.name,
                    totemSoundId = config.profile.totemSoundId,
                    startedAt = runtime.startedWall,
                    endedAt = endedWall,
                    conditioningCompleted = runtime.conditioningCompleted,
                    cuesFired = runtime.count(NightEventKind.GHOST_CUE_FIRED),
                    cuesDeferred = runtime.count(NightEventKind.GHOST_CUE_DEFERRED),
                    bookmarksCount = runtime.count(NightEventKind.USER_BOOKMARK),
                    outcome = (runtime.outcome ?: NightOutcome.COMPLETED).name,
                ),
                runtime.events.map { event ->
                    LiminalEventEntity(
                        sessionId = 0L,
                        kind = event.kind.name,
                        atWall = runtime.wallTimeOf(event.atElapsed),
                        levelDb = event.levelDb,
                        windowIndex = event.windowIndex,
                        pulseIndex = event.pulseIndex,
                    )
                },
            )
        }.onFailure { Log.e(TAG, "Could not log night", it) }
    }

    /** The movement sensor runs exactly while the runtime says so (L4); idempotent both ways. */
    private fun syncSampling(runtime: NightRuntime) {
        val gate = gates.forPlacement(runtime.config.placementMode)
        if (runtime.stillnessSampling && !runtime.isFinished) gate.beginSampling() else gate.stopSampling()
    }

    /** Outside the mutex; a cold background start may be refused and the next alarm attaches it. */
    private fun startService() {
        try {
            serviceLauncher.start()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Foreground service start deferred", e)
        }
    }

    /** Fire-and-forget at an absolute dB level (volume 100 %, gain `10^(dB/20)`); never awaited. */
    private fun ring(cue: PlannedCue, profile: AcousticProfile) {
        cueJob =
            bellPlayer.launch(
                BellCue(soundId = soundFor(cue.kind, profile)),
                BellPlaybackSettings(volumePct = 100f, output = profile.audioOutput, attenuationDb = cue.levelDb),
            )
    }

    private fun stopCue() {
        cueJob?.cancel()
        cueJob = null
    }

    companion object {
        private const val TAG = "ZenLiminal"
        private const val STALE_GRACE_MS = 60 * 60 * 1_000L

        /** A WBTB night whose end is still open is abandoned 14 h after its last save. */
        private const val OPEN_ENDED_STALE_MS = 14 * 60 * 60 * 1_000L

        /** The totem is reserved for lucidity cues; the wake and the "lie down" nod use plain bells. */
        fun soundFor(kind: CueKind, profile: AcousticProfile): String = when (kind) {
            CueKind.CONDITIONING, CueKind.GHOST -> BellCatalog.resolveTotem(profile.totemSoundId).id
            CueKind.WAKE -> BellCatalog.BOWL_SOFT
            CueKind.NOD -> BellCatalog.CHIME_WOOD
        }
    }
}
