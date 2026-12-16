package dev.zen.feature.liminal.session

import android.util.Log
import dev.zen.core.audio.BellCatalog
import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.audio.BellPlayer
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.audio.SensoryArbiter
import dev.zen.core.audio.SensoryArbiterImpl
import dev.zen.core.audio.SensoryPriority
import dev.zen.core.common.ActivePracticeCoordinator
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.BootCountProvider
import dev.zen.core.common.Clock
import dev.zen.core.common.PhenomenonTag
import dev.zen.core.common.PracticeInput
import dev.zen.core.common.PracticeInputKind
import dev.zen.core.common.PracticeInputSource
import dev.zen.core.common.PracticeReceipt
import dev.zen.core.common.ReceiptStatus
import dev.zen.core.database.dao.LiminalDao
import dev.zen.core.database.entity.LiminalEventEntity
import dev.zen.core.database.entity.LiminalSessionEntity
import dev.zen.core.database.entity.NightAnchorObservation
import dev.zen.core.datastore.ActiveLiminalDataStore
import dev.zen.core.datastore.ActiveLiminalSnapshot
import dev.zen.core.datastore.RecallDraftStore
import dev.zen.core.wrist.WristCueDeclineHandler
import dev.zen.core.wrist.WristLink
import dev.zen.core.wrist.WristProtocol
import dev.zen.feature.liminal.data.BridgeStore
import dev.zen.feature.liminal.data.VoiceMemoRecorder
import dev.zen.feature.liminal.data.VoiceMemoStore
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.GateDecision
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.NightRuntime
import dev.zen.feature.liminal.domain.NightTapKind
import dev.zen.feature.liminal.domain.NightTapResult
import dev.zen.feature.liminal.domain.PlannedCue
import dev.zen.feature.liminal.domain.RecallStatus
import dev.zen.feature.liminal.domain.ReturnAction
import dev.zen.feature.liminal.domain.ReturnAnchorReducer
import dev.zen.feature.liminal.domain.WristCueMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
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
    private val memos: VoiceMemoStore,
    private val recorder: VoiceMemoRecorder,
    private val wrist: WristLink,
    @param:ApplicationScope private val appScope: CoroutineScope,
    private val sensoryArbiter: SensoryArbiter,
    private val recallDrafts: RecallDraftStore = RecallDraftStore.None,
    private val bridges: BridgeStore? = null,
    private val sampler: ReturnSampler? = null,
) : LiminalController,
    WristCueDeclineHandler {
    constructor(
        clock: Clock,
        liminalDao: LiminalDao,
        snapshots: ActiveLiminalDataStore,
        alarms: LiminalAlarms,
        bellPlayer: BellPlayer,
        haptics: HapticCuePlayer,
        coordinator: ActivePracticeCoordinator,
        serviceLauncher: LiminalServiceLauncher,
        bootCountProvider: BootCountProvider,
        gates: RemGates,
        memos: VoiceMemoStore,
        recorder: VoiceMemoRecorder,
        wrist: WristLink,
        appScope: CoroutineScope,
        recallDrafts: RecallDraftStore = RecallDraftStore.None,
    ) : this(
        clock = clock,
        liminalDao = liminalDao,
        snapshots = snapshots,
        alarms = alarms,
        bellPlayer = bellPlayer,
        haptics = haptics,
        coordinator = coordinator,
        serviceLauncher = serviceLauncher,
        bootCountProvider = bootCountProvider,
        gates = gates,
        memos = memos,
        recorder = recorder,
        wrist = wrist,
        appScope = appScope,
        sensoryArbiter = SensoryArbiterImpl(haptics, clock),
        recallDrafts = recallDrafts,
    )

    private val mutex = Mutex()
    private val _night = MutableStateFlow<ActiveNight?>(null)
    override val night: StateFlow<ActiveNight?> = _night.asStateFlow()

    /** Serializes the recorder; taken before (never inside) [mutex]. */
    private val memoMutex = Mutex()
    private var memo: PendingMemo? = null
    private var memoCeiling: Job? = null
    private val _recordingMemo = MutableStateFlow(false)
    override val recordingMemo: StateFlow<Boolean> = _recordingMemo.asStateFlow()

    /** Guards [cueJob] and [micOpen], so a Ghost Chime can never start beside an open microphone. */
    private val cueLock = Any()
    private var cueJob: Job? = null
    private var micOpen = false
    private var observationJob: Job? = null

    override suspend fun returnAction(action: ReturnAction) {
        mutex.withLock {
            val active = _night.value ?: return
            val next = LiminalTimeline.returnInput(active.runtime, clock.elapsedRealtime(), action)
            if (next != active.runtime) commit(active.token, next, suspendObservation = action == ReturnAction.REVEAL)
        }
    }

    private fun reserve(runtime: NightRuntime): NightRuntime {
        val state = runtime.anchor ?: return runtime
        if (runtime.phase != NightPhase.OBSERVING_RETURN || _recordingMemo.value || sampler?.possible(runtime) != true) return runtime
        return runtime.copy(anchor = ReturnAnchorReducer.reserve(state, clock.elapsedRealtime()))
    }

    private fun syncObservation(token: String, runtime: NightRuntime, previous: ActiveNight?) {
        val state = runtime.anchor
        if (!runtime.isFinished && previous?.token == token && previous.runtime.anchor == state) return
        observationJob?.cancel()
        observationJob = null
        if (runtime.isFinished || state?.blockStart == null || sampler == null) return
        observationJob = appScope.launch {
            val evidence = try {
                sampler.collect(token, runtime)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            mutex.withLock {
                val current = _night.value ?: return@withLock
                if (current.token != token || current.runtime.isFinished || current.runtime.anchor != state) return@withLock
                observationJob = null
                commit(token, LiminalTimeline.finishObservation(current.runtime, evidence, clock.elapsedRealtime()))
            }
        }
    }

    private suspend fun consumeDraft(config: LiminalConfig) {
        val id = config.bridge?.linkId ?: return
        runCatching { bridges?.consume(id) }
            .onFailure { Log.w(TAG, "Could not retire bridge draft", it) }
    }

    override suspend fun start(config: LiminalConfig): NightStartResult {
        // A Start can beat the restore initializer in a fresh process: restore first, so a saved
        // night is resumed (or logged as interrupted) rather than overwritten, and its memos are not swept.
        if (_night.value == null) restoreIfNeeded()
        if (_night.value?.runtime?.isFinished != false) sweepOrphanMemos()
        val started =
            mutex.withLock {
                if (_night.value?.runtime?.isFinished == false) return@withLock false
                if (config.profile.totemSoundId.startsWith(ResonanceCatalog.PREFIX) ||
                    (config.bridge != null && bridges?.canArm(config) != true)
                ) {
                    return NightStartResult.NEEDS_CALIBRATION
                }
                if (!coordinator.tryAcquire(ActivePracticeType.LIMINAL)) return@withLock false
                val ok = commit(UUID.randomUUID().toString(), LiminalTimeline.start(config, clock.elapsedRealtime(), clock.currentTimeMillis()))
                if (!ok) {
                    coordinator.release(ActivePracticeType.LIMINAL)
                    return@withLock false
                }
                true
            }
        if (!started) return NightStartResult.BUSY
        config.bridge?.let {
            consumeDraft(config)
            haptics.armedReady()
        }
        startService()
        return NightStartResult.STARTED
    }

    override suspend fun tap(feelOnPhone: Boolean): NightTapKind = capture(feelOnPhone, null)

    override suspend fun glyph(tag: PhenomenonTag): NightTapKind = capture(true, tag)

    private suspend fun capture(feelOnPhone: Boolean, tag: PhenomenonTag?): NightTapKind {
        val active = _night.value ?: return NightTapKind.IGNORED
        val source = if (feelOnPhone) PracticeInputSource.PHONE_TOUCH else PracticeInputSource.WRIST
        val receipt = handlePracticeInput(
            PracticeInput(
                practiceToken = active.token,
                eventId = UUID.randomUUID().toString(),
                inputKind = PracticeInputKind.NIGHT_BOOKMARK,
                source = source,
                stageInstanceId = active.runtime.phase.name,
                payload = tag?.name,
                sourceSequence = (active.runtime.receiptLedger.bySource[source]?.highWaterSeq ?: 0L) + 1,
                sourceBootId = bootCountProvider.bootCount(),
            ),
        )
        return NightTapKind.entries.firstOrNull { it.name == receipt.detail } ?: NightTapKind.IGNORED
    }

    /** A failed save must not re-arm the remaining pulses of the interrupted window. */
    private fun suppressAfterFailure(active: ActiveNight, result: NightTapResult) {
        if (result.kind != NightTapKind.BOOKMARKED) return
        val quiet = result.runtime.copy(events = active.runtime.events, captureFailed = true)
        _night.value = active.copy(runtime = quiet)
        syncSampling(quiet)
        syncObservation(active.token, quiet, active)
        alarms.cancel()
        LiminalTimeline.nextBoundaryAt(quiet)?.let { alarms.schedule(active.token, quiet.transitionSeq, it) }
    }

    override suspend fun handlePracticeInput(input: PracticeInput): PracticeReceipt {
        if (_night.value == null) restoreIfNeeded()
        val nowElapsed = clock.elapsedRealtime()
        var tapKind = NightTapKind.IGNORED
        val tag = PhenomenonTag.entries.firstOrNull { it.name == input.payload }
        val receipt =
            mutex.withLock {
                val active =
                    _night.value
                        ?: return@withLock PracticeReceipt(
                            practiceToken = input.practiceToken,
                            eventId = input.eventId,
                            source = input.source,
                            sourceSequence = input.sourceSequence,
                            status = ReceiptStatus.IGNORED,
                            detail = "NO_ACTIVE_NIGHT",
                        )
                active.runtime.receiptLedger.preflight(input, active.token)?.let { preflightReceipt ->
                    return@withLock preflightReceipt
                }
                val supported = input.inputKind == PracticeInputKind.NIGHT_BOOKMARK || input.inputKind == PracticeInputKind.NIGHT_WAKE_ACK
                val runtime = active.runtime
                val stageMismatch = input.stageInstanceId != null && input.stageInstanceId != runtime.phase.name
                val invalidTag = input.payload != null && (tag == null || (input.source == PracticeInputSource.WRIST && !runtime.config.glyphs) || input.inputKind != PracticeInputKind.NIGHT_BOOKMARK)
                val misplacedAck = input.inputKind == PracticeInputKind.NIGHT_WAKE_ACK && runtime.phase != NightPhase.WBTB_WAKE
                if (!supported || stageMismatch || invalidTag || misplacedAck || input.ageMs < 0 || _recordingMemo.value) {
                    val ignored =
                        PracticeReceipt(
                            practiceToken = input.practiceToken,
                            eventId = input.eventId,
                            source = input.source,
                            sourceSequence = input.sourceSequence,
                            status = ReceiptStatus.IGNORED,
                            detail = when {
                                stageMismatch || misplacedAck -> "STAGE_MISMATCH"
                                invalidTag -> "INVALID_GLYPH"
                                else -> "UNSUPPORTED_KIND"
                            },
                        )
                    val updatedRuntime = active.runtime.copy(receiptLedger = active.runtime.receiptLedger.record(input, ignored))
                    return@withLock if (commit(active.token, updatedRuntime)) ignored else ignored.copy(status = ReceiptStatus.SAVE_FAILED)
                }
                // Delayed bookmarks retain uncertainty and are never backdated to cancel cues already delivered.
                val timingUncertain = input.ageMs > PracticeInput.MAX_COUNT_AGE_MS
                val id = runCatching { UUID.fromString(input.eventId) }.getOrElse {
                    UUID.nameUUIDFromBytes("${active.token}:${input.eventId}".toByteArray())
                }.toString()
                val episode = runtime.events.firstOrNull { it.eventUuid == id }
                val last = runtime.events.lastOrNull { it.kind == NightEventKind.USER_BOOKMARK }
                val repeated = last != null && last.inputSource == input.source.name && last.originalTag == tag?.name &&
                    nowElapsed - last.atElapsed in 0L until 800L
                val result = when {
                    runtime.phase == NightPhase.WBTB_WAKE || runtime.phase == NightPhase.CONDITIONING || runtime.isFinished ->
                        LiminalTimeline.tap(runtime, nowElapsed)

                    episode != null -> {
                        // A shared episode ID may refine a plain report across devices. Preserve the original.
                        val events = runtime.events.map {
                            if (it == episode && it.phenomenonTag == null && tag != null) it.copy(phenomenonTag = tag.name) else it
                        }
                        NightTapResult(runtime.copy(events = events), NightTapKind.BOOKMARKED)
                    }

                    repeated -> {
                        // Still interrupt a new window or observation block even when the row merges.
                        val tap = LiminalTimeline.tap(runtime, nowElapsed)
                        tap.copy(runtime = tap.runtime.copy(events = runtime.events))
                    }

                    else -> {
                        val tap = LiminalTimeline.tap(runtime, nowElapsed)
                        val event = tap.runtime.events.last().copy(
                            eventUuid = id,
                            phenomenonTag = tag?.name,
                            originalTag = tag?.name,
                            inputSource = input.source.name,
                            captureUncertaintyMs = input.ageMs,
                        )
                        tap.copy(runtime = tap.runtime.copy(events = runtime.events + event))
                    }
                }
                if (result.kind == NightTapKind.BOOKMARKED && episode == null) stopCue()
                tapKind = result.kind
                val status =
                    when (result.kind) {
                        NightTapKind.BOOKMARKED, NightTapKind.WAKE_ACKNOWLEDGED -> ReceiptStatus.ACCEPTED
                        NightTapKind.IGNORED -> ReceiptStatus.IGNORED
                    }
                val detail =
                    when {
                        result.kind != NightTapKind.IGNORED -> result.kind.name
                        active.runtime.phase == NightPhase.CONDITIONING -> "CONDITIONING"
                        else -> "IGNORED"
                    }
                val candidateReceipt =
                    PracticeReceipt(
                        practiceToken = input.practiceToken,
                        eventId = input.eventId,
                        source = input.source,
                        sourceSequence = input.sourceSequence,
                        status = status,
                        detail = detail,
                        timingUncertain = timingUncertain,
                    )
                val updatedRuntime =
                    result.runtime.copy(
                        receiptLedger = result.runtime.receiptLedger.record(input, candidateReceipt),
                    )
                if (!commit(active.token, updatedRuntime)) {
                    suppressAfterFailure(active, result)
                    tapKind = NightTapKind.IGNORED
                    return@withLock candidateReceipt.copy(status = ReceiptStatus.SAVE_FAILED, detail = "SAVE_FAILED")
                }
                candidateReceipt
            }
        if (receipt.status == ReceiptStatus.ACCEPTED) {
            val feelOnPhone = input.source != PracticeInputSource.WRIST
            when (tapKind) {
                NightTapKind.BOOKMARKED ->
                    if (feelOnPhone && _night.value?.runtime?.phase != NightPhase.OBSERVING_RETURN) {
                        sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = nowElapsed) { if (tag != null) it.glyph(tag) else it.beadTick() }
                    }

                NightTapKind.WAKE_ACKNOWLEDGED -> {
                    stopCue()
                    if (feelOnPhone && _night.value?.runtime?.phase != NightPhase.OBSERVING_RETURN) {
                        sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = nowElapsed) { it.milestoneTick() }
                    }
                }

                NightTapKind.IGNORED -> Unit
            }
        }
        return receipt
    }

    override suspend fun startVoiceMemo(): Boolean = memoMutex.withLock {
        if (memo != null) return@withLock true
        val now = clock.elapsedRealtime()
        val bookmarked =
            mutex.withLock {
                val active = _night.value ?: return@withLock null
                val runtime = active.runtime
                val allowed = runtime.config.voiceRecall && !runtime.isFinished && runtime.phase !in NO_MEMO_PHASES
                if (!allowed) return@withLock null
                val result = LiminalTimeline.tap(runtime, now)
                if (result.kind != NightTapKind.BOOKMARKED) return@withLock null
                stopCue()
                val event = result.runtime.events.last().copy(eventUuid = UUID.randomUUID().toString(), inputSource = "PHONE_VOICE")
                if (!commit(active.token, result.runtime.copy(events = runtime.events + event), suspendObservation = true)) {
                    suppressAfterFailure(active, result)
                    return@withLock null
                }
                PendingMemo(
                    token = active.token,
                    bookmarkElapsed = now,
                    nightStartedWall = runtime.startedWall,
                    bookmarkWall = runtime.wallTimeOf(now),
                    name = memos.newName(runtime.startedWall, runtime.wallTimeOf(now)),
                )
            } ?: return@withLock false
        muteForMemo()
        val file = memos.fileFor(bookmarked.name)
        if (file == null || !recorder.start(file)) {
            unmute()
            if (_night.value?.runtime?.anchor != null) returnAction(ReturnAction.INPUT)
            // The bookmark stands. Stay silent during observation.
            if (_night.value?.runtime?.phase != NightPhase.OBSERVING_RETURN) sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = clock.elapsedRealtime()) { it.beadTick() }
            return@withLock false
        }
        memo = bookmarked
        _recordingMemo.value = true
        // H7 is suppressed during quiet observation.
        if (_night.value?.runtime?.phase != NightPhase.OBSERVING_RETURN) sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = clock.elapsedRealtime()) { it.memoListening() }
        memoCeiling =
            appScope.launch {
                delay(MEMO_CEILING_MS)
                memoMutex.withLock { if (memo === bookmarked) finishMemo() }
            }
        true
    }

    override suspend fun stopVoiceMemo() = memoMutex.withLock {
        memoCeiling?.cancel()
        finishMemo()
    }

    /** Closes the microphone and links the memo to its bookmark; call while holding [memoMutex]. */
    private suspend fun finishMemo() {
        val pending = memo ?: return
        memo = null
        memoCeiling = null
        _recordingMemo.value = false
        val length = recorder.stop()
        unmute()
        if (_night.value?.runtime?.anchor != null) returnAction(ReturnAction.INPUT)
        if (length == null) {
            memos.delete(pending.name)
            return
        }
        val linked =
            mutex.withLock {
                val active = _night.value
                if (active == null || active.token != pending.token || active.runtime.isFinished) return@withLock false
                commit(active.token, LiminalTimeline.attachMemo(active.runtime, pending.bookmarkElapsed, pending.name))
            }
        if (linked) {
            // H8: Soft closing tick only after durable link succeeds.
            if (_night.value?.runtime?.phase != NightPhase.OBSERVING_RETURN) sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = clock.elapsedRealtime()) { it.memoRetained() }
            return
        }
        // The night ended (and was logged) while recording: link the row directly.
        val rows = runCatching { liminalDao.attachMemoPath(pending.nightStartedWall, pending.bookmarkWall, pending.name) }.getOrDefault(0)
        if (rows == 0) {
            memos.delete(pending.name)
        } else {
            sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = clock.elapsedRealtime()) { it.memoRetained() }
        }
    }

    override suspend fun end() {
        stopCue()
        stopVoiceMemo()
        sensoryArbiter.stopAll()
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
        var wristCue = WristCueMode.OFF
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
                    val decision = gates.forNight(transition.runtime.config).evaluateBeforeCue()
                    if (decision is GateDecision.Defer) transition = LiminalTimeline.defer(transition, decision.by)
                }
                val config = transition.runtime.config
                val carried = config.bridge != null && (transition.cue?.kind == CueKind.GHOST || transition.cue?.kind == CueKind.CONDITIONING)
                if (carried && bridges?.matches(config) != true) {
                    // Replace the tentative fired event before committing the receipt. Never replay on regain.
                    val rt = transition.runtime
                    val skipped = rt.events.last().copy(kind = NightEventKind.CALIBRATION_SKIPPED, levelDb = null)
                    transition = transition.copy(
                        runtime = rt.copy(events = rt.events.dropLast(1) + skipped, cuesMissed = rt.cuesMissed + 1),
                        cue = null,
                    )
                }
                cue = transition.cue
                profile = if (carried && cue != null) config.bridge?.profile() else config.profile
                wristCue = transition.runtime.config.wristCue
                val runtimeToPersist =
                    if (transition.cue != null) {
                        transition.runtime.copy(claimedOutputSeq = transition.runtime.transitionSeq)
                    } else {
                        transition.runtime
                    }
                // Commit even when nothing was due (an early delivery): this re-arms the alarm.
                commit(token, runtimeToPersist)
            }
        if (!handled) return
        startService()
        val due = cue
        val playback = profile
        // A wake alarm must not ring into an open voice-memo mic; save the memo first.
        if (due?.kind == CueKind.WAKE) stopVoiceMemo()
        if (due != null && playback != null) {
            mutex.withLock {
                val current = _night.value
                if (current?.token == token && current.runtime.transitionSeq == current.runtime.claimedOutputSeq) {
                    deliver(due, playback, wristCue)
                }
            }
        }
        // A night that ends by itself closes the microphone too.
        if (_night.value?.runtime?.isFinished == true) stopVoiceMemo()
    }

    override suspend fun restoreIfNeeded() {
        val restored =
            mutex.withLock {
                if (_night.value != null) return@withLock false
                val snapshot = snapshots.get() ?: return@withLock false
                val runtime = NightRuntimeCodec.decode(snapshot.payloadJson)
                runtime?.let { consumeDraft(it.config) }
                if (runtime?.isFinished == true) {
                    val saved =
                        log(
                            token = snapshot.token,
                            runtime = runtime,
                            endedWall = runtime.wallTimeOf(runtime.endedElapsed ?: clock.elapsedRealtime()),
                        )
                    if (saved) snapshots.clear()
                    alarms.cancel()
                    coordinator.release(ActivePracticeType.LIMINAL)
                    return@withLock false
                }
                val nowWall = clock.currentTimeMillis()
                val stale =
                    runtime == null ||
                        snapshot.bootCount != bootCountProvider.bootCount() ||
                        nowWall > (snapshot.plannedEndWallMs ?: (snapshot.savedAtWallMs + OPEN_ENDED_STALE_MS)) + STALE_GRACE_MS
                if (stale) {
                    // elapsedRealtime from another boot is meaningless: close the night at its last save.
                    val saved =
                        if (runtime != null) {
                            log(
                                token = snapshot.token,
                                runtime = LiminalTimeline.end(runtime, runtime.startedElapsed, NightOutcome.INTERRUPTED),
                                endedWall = snapshot.savedAtWallMs,
                            )
                        } else {
                            true
                        }
                    if (saved) snapshots.clear()
                    alarms.cancel()
                    coordinator.release(ActivePracticeType.LIMINAL)
                    return@withLock false
                }
                // A sit holds the claim: nothing runs beside it, and the night stays on disk.
                if (!coordinator.tryAcquire(ActivePracticeType.LIMINAL)) return@withLock false
                // Do not advance here: an overdue boundary re-arms in the past and fires at once,
                // so onAlarm (not restore) rings its cue exactly once.
                val recovered = if (runtime.anchor?.blockStart != null) {
                    runtime.copy(anchor = runtime.anchor.copy(blockStart = null), transitionSeq = runtime.transitionSeq + 1)
                } else {
                    runtime
                }
                commit(snapshot.token, recovered)
            }
        if (restored) startService()
    }

    override fun dismissFinished() {
        _night.compareAndSet(_night.value?.takeIf { it.runtime.isFinished }, null)
    }

    /** Publishes [runtime] and makes it durable: next alarm + snapshot, or idempotent log + cleanup when finished. */
    private suspend fun commit(token: String, proposed: NightRuntime, suspendObservation: Boolean = false): Boolean {
        val runtime = if (suspendObservation) proposed else reserve(proposed)
        val previous = _night.value
        _night.value = ActiveNight(token, runtime)
        syncSampling(runtime)
        if (runtime.isFinished) {
            syncObservation(token, runtime, previous)
            alarms.cancel()
            val saved = log(token, runtime, endedWall = runtime.wallTimeOf(runtime.endedElapsed ?: clock.elapsedRealtime()))
            if (saved) {
                runCatching { snapshots.clear() }
                    .onFailure { Log.w(TAG, "Could not clear active night snapshot after Room commit", it) }
            }
            coordinator.release(ActivePracticeType.LIMINAL)
            return true
        }
        val next = LiminalTimeline.nextBoundaryAt(runtime)
        val persisted =
            try {
                snapshots.save(
                    ActiveLiminalSnapshot(
                        token = token,
                        bootCount = bootCountProvider.bootCount(),
                        savedAtWallMs = clock.currentTimeMillis(),
                        plannedEndWallMs = runtime.endsAtElapsed?.let(runtime::wallTimeOf),
                        payloadJson = NightRuntimeCodec.encode(runtime),
                    ),
                )
                true
            } catch (e: IOException) {
                Log.e(TAG, "Could not persist active night snapshot; rolling back", e)
                _night.value = previous
                previous?.runtime?.let(::syncSampling)
                false
            }
        if (!persisted) return false
        if (runtime.anchor != null && previous?.runtime?.anchor != runtime.anchor) alarms.cancel()
        syncObservation(token, runtime, previous)
        if (next != null) alarms.schedule(token, runtime.transitionSeq, next) else alarms.cancel()
        return true
    }

    private suspend fun log(token: String, runtime: NightRuntime, endedWall: Long): Boolean {
        val config = runtime.config
        return runCatching {
            val id =
                liminalDao.insertSessionWithEvents(
                    LiminalSessionEntity(
                        mode = config.mode.name,
                        placementMode = config.placementMode.name,
                        profileName = config.profile.name,
                        totemSoundId = config.bridge?.descriptor?.soundId ?: config.profile.totemSoundId,
                        bridgeDescriptorJson = config.bridge?.descriptor?.encode(),
                        bridgeSourceSessionId = config.bridge?.let { liminalDao.link(it.linkId)?.sourceSessionId },
                        startedAt = runtime.startedWall,
                        endedAt = endedWall,
                        conditioningCompleted = runtime.conditioningCompleted,
                        cuesFired = runtime.count(NightEventKind.GHOST_CUE_FIRED),
                        cuesDeferred = runtime.count(NightEventKind.GHOST_CUE_DEFERRED),
                        bookmarksCount = runtime.count(NightEventKind.USER_BOOKMARK),
                        outcome = (runtime.outcome ?: NightOutcome.COMPLETED).name,
                        practiceToken = token,
                    ),
                    runtime.events.mapIndexed { index, event ->
                        LiminalEventEntity(
                            sessionId = 0L,
                            kind = event.kind.name,
                            atWall = runtime.wallTimeOf(event.atElapsed),
                            levelDb = event.levelDb,
                            windowIndex = event.windowIndex,
                            pulseIndex = event.pulseIndex,
                            audioMemoPath = event.audioMemo,
                            eventUuid = event.eventUuid ?: UUID.nameUUIDFromBytes("$token:${event.kind}:${event.atElapsed}:$index".toByteArray()).toString(),
                            phenomenonTag = event.phenomenonTag, originalTag = event.originalTag,
                            inputSource = event.inputSource, captureUncertaintyMs = event.captureUncertaintyMs,
                        )
                    },
                    runtime.anchor?.let { anchor ->
                        NightAnchorObservation(
                            id = token, nightId = 0L,
                            lastInputWall = anchor.lastInput?.let(runtime::wallTimeOf),
                            evidenceStartWall = anchor.evidence?.start?.let(runtime::wallTimeOf),
                            evidenceEndWall = anchor.evidence?.end?.let(runtime::wallTimeOf),
                            chosenAnchorWall = anchor.chosen?.let(runtime::wallTimeOf),
                            quality = anchor.quality.name, fallback = anchor.decision.name,
                            source = when (anchor.evidence?.wrist) {
                                true -> "WRIST"
                                false -> "MATTRESS"
                                null -> "NONE"
                            },
                            algorithmVersion = anchor.algorithmVersion,
                            automaticStart = anchor.automaticStart,
                        )
                    },
                )
            runCatching {
                if (RecallStatus.parse(liminalDao.recallStatusOf(id)) == RecallStatus.UNKNOWN) {
                    recallDrafts.markUnfinished(id)
                }
            }.onFailure { Log.w(TAG, "Could not mark unfinished recall", it) }
            true
        }.onFailure { Log.e(TAG, "Could not log night", it) }.getOrDefault(false)
    }

    /** Before a new night: drops memo files no logged bookmark links (half-written after process death). */
    private suspend fun sweepOrphanMemos() {
        if (memoMutex.withLock { memo != null }) return
        runCatching { memos.deleteOrphans(liminalDao.allMemoPaths().toSet()) }
            .onFailure { Log.w(TAG, "Could not sweep voice memos", it) }
    }

    /** The movement sensor runs exactly while the runtime says so (L4); idempotent both ways. */
    private fun syncSampling(runtime: NightRuntime) {
        val gate = gates.forNight(runtime.config)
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

    /**
     * Ghost Chimes may go to the wrist as a micro-vibration (plan 0003 §5.2); every other cue rings.
     * The Bluetooth send runs on the app scope, never awaited here: `onAlarm` runs inside `goAsync`.
     * A wrist-only chime that no watch accepted rings after all, unless the night has ended.
     */
    private fun deliver(cue: PlannedCue, profile: AcousticProfile, mode: WristCueMode) {
        // Someone speaking a memo is awake: no Ghost Chime, on either side.
        if (isMuted(cue)) return
        if (cue.kind != CueKind.GHOST || mode == WristCueMode.OFF) {
            ring(cue, profile)
            return
        }
        if (mode == WristCueMode.WITH_CHIME) ring(cue, profile)
        // The chime that rang already is the fallback; only a wrist-only cue can be left with nothing.
        if (mode == WristCueMode.WRIST_ONLY && !profile.totemSoundId.startsWith(ResonanceCatalog.PREFIX)) synchronized(cueLock) { onTheWrist = OnTheWrist(cue, profile) }
        appScope.launch {
            val tapped = wrist.send(WristProtocol.GHOST_TAP, WristProtocol.encodePulse(cue.pulseIndex ?: 0))
            if (!tapped) ringAfterAll(cue.pulseIndex ?: 0)
        }
    }

    /** The wrist-only chime last sent to the watch, kept until it is answered for. */
    private class OnTheWrist(
        val cue: PlannedCue,
        val profile: AcousticProfile,
    )

    private var onTheWrist: OnTheWrist? = null

    /** The watch sits on its charger and could not buzz: the bedside chime rings after all. */
    override fun onGhostTapDeclined(pulseIndex: Int) = ringAfterAll(pulseIndex)

    private fun ringAfterAll(pulseIndex: Int) {
        val pending =
            synchronized(cueLock) {
                onTheWrist?.takeIf { (it.cue.pulseIndex ?: 0) == pulseIndex }?.also { onTheWrist = null }
            } ?: return
        if (_night.value?.runtime?.isFinished == false) ring(pending.cue, pending.profile)
    }

    /** Fire-and-forget at an absolute dB level (volume 100 %, gain `10^(dB/20)`); never awaited. */
    private fun ring(cue: PlannedCue, profile: AcousticProfile) {
        synchronized(cueLock) {
            if (isMuted(cue)) return
            cueJob =
                bellPlayer.launch(
                    BellCue(soundId = soundFor(cue.kind, profile)),
                    BellPlaybackSettings(volumePct = 100f, output = profile.audioOutput, attenuationDb = cue.levelDb),
                )
        }
    }

    private fun stopCue() {
        synchronized(cueLock) {
            cueJob?.cancel()
            cueJob = null
            onTheWrist = null
        }
    }

    private fun isMuted(cue: PlannedCue): Boolean = synchronized(cueLock) { micOpen && cue.kind == CueKind.GHOST }

    /** Silences whatever is ringing and holds back Ghost Chimes until [unmute]. */
    private fun muteForMemo() {
        synchronized(cueLock) {
            micOpen = true
            stopCue()
        }
    }

    private fun unmute() {
        synchronized(cueLock) { micOpen = false }
    }

    private data class PendingMemo(
        val token: String,
        val bookmarkElapsed: Long,
        val nightStartedWall: Long,
        val bookmarkWall: Long,
        val name: String,
    )

    companion object {
        private const val TAG = "ZenLiminal"
        private const val STALE_GRACE_MS = 60 * 60 * 1_000L

        /** Plan 0003 §3: a memo never runs longer than 3 minutes. */
        const val MEMO_CEILING_MS = 3 * 60 * 1_000L

        /** A WBTB night whose end is still open is abandoned 14 h after its last save. */
        private const val OPEN_ENDED_STALE_MS = 14 * 60 * 60 * 1_000L

        /** Awake priming, and a ringing wake (a tap acknowledges it), never record. */
        private val NO_MEMO_PHASES = setOf(NightPhase.CONDITIONING, NightPhase.WBTB_WAKE)

        /** The totem is reserved for lucidity cues; the wake and the "lie down" nod use plain bells. */
        fun soundFor(kind: CueKind, profile: AcousticProfile): String = when (kind) {
            CueKind.CONDITIONING, CueKind.GHOST -> profile.totemSoundId
            CueKind.WAKE -> BellCatalog.BOWL_SOFT
            CueKind.NOD -> BellCatalog.CHIME_WOOD
        }
    }
}
