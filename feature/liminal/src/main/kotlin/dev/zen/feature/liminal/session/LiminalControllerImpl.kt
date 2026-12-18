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
import dev.zen.feature.liminal.domain.ContractRecord
import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.Delivery
import dev.zen.feature.liminal.domain.GateDecision
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightEventKind
import dev.zen.feature.liminal.domain.NightOutcome
import dev.zen.feature.liminal.domain.NightOutputPolicy
import dev.zen.feature.liminal.domain.NightOutputs
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.NightRuntime
import dev.zen.feature.liminal.domain.NightTapKind
import dev.zen.feature.liminal.domain.NightTapResult
import dev.zen.feature.liminal.domain.PlannedCue
import dev.zen.feature.liminal.domain.RecallStatus
import dev.zen.feature.liminal.domain.ReturnAction
import dev.zen.feature.liminal.domain.ReturnAnchorReducer
import dev.zen.feature.liminal.domain.SilenceContract
import dev.zen.feature.liminal.domain.Suppression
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
import kotlinx.serialization.json.Json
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
    private val routeCheck: NightRouteCheck? = null,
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

    override suspend fun setQuiet(quiet: Boolean) {
        val saved = mutex.withLock {
            val active = _night.value ?: return
            val rt = active.runtime
            if (rt.isFinished || rt.outputs.quiet == quiet || rt.config.contract.captureOnly) return
            val now = clock.elapsedRealtime()
            if (quiet) stopCue()
            val state = rt.outputs.copy(quiet = quiet, quietThrough = if (quiet) rt.outputs.quietThrough else now)
            val next = rt.copy(
                outputs = state,
                transitionSeq = rt.transitionSeq + 1,
                stillnessSampling = false,
                anchor = rt.anchor?.copy(blockStart = null),
            )
            val persisted = commit(active.token, next)
            if (!persisted && quiet) retainSilence(active, next.copy(quietFailed = true))
            persisted
        }
        if (saved && quiet) sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, clock.elapsedRealtime()) { it.pausedCue() }
    }

    private fun reserve(runtime: NightRuntime): NightRuntime {
        if (runtime.outputs.quiet || runtime.outputs.recording || clock.elapsedRealtime() >= runtime.outputs.cutoffElapsed) return runtime
        val state = runtime.anchor ?: return runtime
        if (runtime.phase != NightPhase.OBSERVING_RETURN || _recordingMemo.value || sampler?.possible(runtime) != true) return runtime
        return runtime.copy(anchor = ReturnAnchorReducer.reserve(state, clock.elapsedRealtime()))
    }

    private fun syncObservation(token: String, runtime: NightRuntime, previous: ActiveNight?) {
        val state = runtime.anchor
        if (!runtime.isFinished && previous?.token == token && previous.runtime.anchor == state && previous.runtime.outputs.quiet == runtime.outputs.quiet) return
        observationJob?.cancel()
        observationJob = null
        if (runtime.isFinished || runtime.outputs.quiet || runtime.outputs.recording || state?.blockStart == null || sampler == null) return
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
                if (!config.contract.captureOnly && (config.bridge == null || config.mode == LiminalMode.WBTB_CANWILD) &&
                    routeCheck?.reason(config, false) == Suppression.CALIBRATION
                ) {
                    return NightStartResult.NEEDS_CALIBRATION
                }
                if (config.profile.totemSoundId.startsWith(ResonanceCatalog.PREFIX) ||
                    (config.bridge != null && bridges?.canArm(config) != true)
                ) {
                    return NightStartResult.NEEDS_CALIBRATION
                }
                if (LiminalTimeline.scheduleBlocker(config, clock.elapsedRealtime(), clock.currentTimeMillis()) != null) {
                    return NightStartResult.NOT_SCHEDULABLE
                }
                if (!coordinator.tryAcquire(ActivePracticeType.LIMINAL)) return@withLock false
                val ok = try {
                    commit(UUID.randomUUID().toString(), LiminalTimeline.start(config, clock.elapsedRealtime(), clock.currentTimeMillis()))
                } catch (thrown: Throwable) {
                    coordinator.release(ActivePracticeType.LIMINAL)
                    throw thrown
                }
                if (!ok) {
                    coordinator.release(ActivePracticeType.LIMINAL)
                    return@withLock false
                }
                true
            }
        if (!started) return NightStartResult.BUSY
        config.bridge?.takeUnless { config.contract.captureOnly }?.let {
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
        retainSilence(active, quiet)
    }

    private fun retainSilence(active: ActiveNight, quiet: NightRuntime) {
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
                    (!runtime.outputs.quiet && (runtime.phase == NightPhase.WBTB_WAKE || runtime.phase == NightPhase.CONDITIONING)) || runtime.isFinished ->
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
                        sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = nowElapsed) { if (tag != null) it.glyph(tag) else it.receipt() }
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
                val allowed = runtime.config.voiceRecall && !runtime.isFinished && (runtime.outputs.quiet || runtime.phase !in NO_MEMO_PHASES)
                if (!allowed) return@withLock null
                val result = LiminalTimeline.tap(runtime, now)
                if (result.kind != NightTapKind.BOOKMARKED) return@withLock null
                stopCue()
                val event = result.runtime.events.last().copy(eventUuid = UUID.randomUUID().toString(), inputSource = "PHONE_VOICE")
                if (!commit(active.token, result.runtime.copy(events = runtime.events + event, outputs = result.runtime.outputs.copy(recording = true)), suspendObservation = true)) {
                    suppressAfterFailure(active, result)
                    return@withLock null
                }
                PendingMemo(
                    token = active.token,
                    bookmarkElapsed = now,
                    eventUuid = requireNotNull(event.eventUuid),
                    name = memos.newName(runtime.startedWall, runtime.wallTimeOf(now)),
                )
            } ?: return@withLock false
        muteForMemo()
        val file = memos.fileFor(bookmarked.name)
        if (file == null || !recorder.start(file)) {
            finishShelter(bookmarked.token)
            if (_night.value?.runtime?.anchor != null) returnAction(ReturnAction.INPUT)
            // The bookmark stands. Stay silent during observation.
            if (_night.value?.runtime?.phase != NightPhase.OBSERVING_RETURN) sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = clock.elapsedRealtime()) { it.receipt() }
            return@withLock false
        }
        memo = bookmarked
        _recordingMemo.value = true
        // H7 is suppressed during quiet observation.
        if (_night.value?.runtime?.phase != NightPhase.OBSERVING_RETURN) sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = clock.elapsedRealtime()) { it.apertureOpen() }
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
    private suspend fun finishMemo() = VoiceMemoStore.mutations.withLock { finalizeRecording() }

    private suspend fun finalizeRecording() {
        val pending = memo ?: return
        memo = null
        memoCeiling = null
        _recordingMemo.value = false
        val length = recorder.stop()
        finishShelter(pending.token)
        if (_night.value?.runtime?.anchor != null) returnAction(ReturnAction.INPUT)
        if (length == null) {
            memos.delete(pending.name)
            return
        }
        val linked =
            mutex.withLock {
                val active = _night.value
                if (active == null || active.token != pending.token || active.runtime.isFinished) return@withLock false
                val updated = LiminalTimeline.attachMemo(active.runtime, pending.bookmarkElapsed, pending.name, pending.eventUuid)
                updated !== active.runtime && commit(active.token, updated)
            }
        if (linked) {
            // H8: Soft closing tick only after durable link succeeds.
            if (_night.value?.runtime?.phase != NightPhase.OBSERVING_RETURN) sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = clock.elapsedRealtime()) { it.apertureSeal() }
            return
        }
        // The night ended (and was logged) while recording: link the row directly.
        val rows = runCatching { liminalDao.attachMemoPath(pending.eventUuid, pending.name) }.getOrDefault(0)
        if (rows == 0) {
            memos.delete(pending.name)
        } else {
            sensoryArbiter.request(SensoryPriority.CAPTURE_ACK, createdAtElapsed = clock.elapsedRealtime()) { it.apertureSeal() }
        }
    }

    private suspend fun finishShelter(token: String) {
        mutex.withLock {
            val rt = _night.value?.takeIf { it.token == token }?.runtime
            if (rt != null && !rt.isFinished) commit(token, rt.copy(outputs = rt.outputs.shelter(clock.elapsedRealtime()).copy(recording = false)))
            unmute()
        }
    }

    override suspend fun end() {
        stopCue()
        stopVoiceMemo()
        sensoryArbiter.stopAll()
        mutex.withLock {
            stopCue()
            val active = _night.value ?: return@withLock
            if (active.runtime.isFinished) return@withLock
            commit(active.token, LiminalTimeline.end(active.runtime, clock.elapsedRealtime()))
        }
    }

    override suspend fun onAlarm(token: String, sequenceNumber: Int) {
        if (_night.value == null) restoreIfNeeded()
        val handled = mutex.withLock {
            val active = _night.value ?: return
            if (active.token != token || active.runtime.transitionSeq != sequenceNumber || active.runtime.isFinished) return
            var transition = LiminalTimeline.advanceDue(active.runtime, clock.elapsedRealtime())
            val cue = transition.cue ?: return@withLock commit(token, transition.runtime)
            val rt = transition.runtime
            val config = rt.config
            val carried = config.bridge != null && cue.kind in setOf(CueKind.GHOST, CueKind.CONDITIONING)
            val profile = if (carried) requireNotNull(config.bridge).profile() else config.profile
            suspend fun refusal(): Suppression? {
                val pre = NightOutputPolicy.reason(rt, cue, clock.elapsedRealtime(), clock.currentTimeMillis())
                if (pre in setOf(Suppression.ENDED, Suppression.QUIET, Suppression.SHELTER, Suppression.RECORDING, Suppression.CUTOFF)) return pre
                val reason = routeCheck?.reason(config, carried)
                return NightOutputPolicy.reason(
                    rt,
                    cue,
                    clock.elapsedRealtime(),
                    clock.currentTimeMillis(),
                    matched = reason != Suppression.CALIBRATION && (!carried || bridges?.matches(config) == true),
                    unavailable = reason ?: if (bellPlayer.isOutputStreamMuted(profile.audioOutput)) Suppression.MUTED else null,
                )
            }
            var reason = refusal()
            if (reason == null && LiminalTimeline.isGated(rt, cue)) {
                val decision = gates.forNight(config).evaluateBeforeCue()
                if (decision is GateDecision.Defer) {
                    transition = LiminalTimeline.defer(transition, decision.by)
                    return@withLock commit(token, transition.runtime)
                }
                reason = refusal()
            }
            val next = rt.outputs.record(cue, reason, rt.startedElapsed)
            if (reason != null || next == rt.outputs) {
                val events = if (cue.kind == CueKind.NOD) rt.events else rt.events.dropLast(1)
                return@withLock commit(token, rt.copy(events = events, outputs = next, cuesMissed = rt.cuesMissed + 1))
            }
            val claimed = rt.copy(outputs = next, claimedOutputSeq = rt.transitionSeq)
            if (!commit(token, claimed)) return@withLock false
            val id = next.receipts.last().id
            val late = refusal()
            if (late != null) {
                val stopped = next.copy(receipts = next.receipts.map { if (it.id == id) it.copy(status = Delivery.SKIPPED, reason = late) else it })
                return@withLock commit(token, claimed.copy(outputs = stopped))
            }
            val now = clock.elapsedRealtime()
            val deadline = minOf(
                now + if (cue.kind == CueKind.GHOST) NightOutputPolicy.GHOST_MS else 25000L,
                next.cutoffElapsed,
                now + (next.cutoffWall - clock.currentTimeMillis()),
            )
            synchronized(cueLock) {
                if (!micOpen && deadline > now) {
                    cueJob = bellPlayer.launch(
                        BellCue(soundId = soundFor(cue.kind, profile)),
                        BellPlaybackSettings(
                            volumePct = 100f,
                            output = profile.audioOutput,
                            attenuationDb = cue.levelDb,
                            nightDeadlineElapsed = deadline,
                            onNightEmission = { resolveOutput(token, id, Delivery.EMITTED) },
                        ),
                    )
                }
            }
            true
        }
        if (!handled) return
        startService()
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
                val outputs = recovered.outputs.recover()
                commit(snapshot.token, recovered.copy(outputs = if (outputs.recording) outputs.shelter(clock.elapsedRealtime()).copy(recording = false) else outputs))
            }
        if (restored) startService()
    }

    override fun dismissFinished() {
        _night.compareAndSet(_night.value?.takeIf { it.runtime.isFinished }, null)
    }

    /** Publishes [runtime] and makes it durable: next alarm + snapshot, or idempotent log + cleanup when finished. */
    private suspend fun commit(token: String, proposed: NightRuntime, suspendObservation: Boolean = false): Boolean {
        val runtime = (if (suspendObservation) proposed else reserve(proposed)).copy(quietFailed = false)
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
        val state = runtime.outputs.recover()
        val receipts = state.receipts.toMutableList()
        val c = runtime.config
        val wake = c.mode == LiminalMode.WBTB_CANWILD
        val windows = if (wake) c.wbtbReboundOffsets.size.coerceAtMost(3) else c.cueWindowCount.coerceIn(1, 3)
        val contract = ContractRecord(
            c.contract, state.cutoffWall, c.runBedtimeConditioning, wake, wake && (!c.returnPolicy.observe || c.returnPolicy.nod),
            if (c.contract.captureOnly) 0 else windows * c.ladderPulsesPerWindow.coerceIn(1, 3), state.claimedPulses, state.claimedAudioMs, state.quiet,
        )

        val config = runtime.config
        return runCatching {
            val id =
                liminalDao.insertSessionWithEvents(
                    LiminalSessionEntity(
                        mode = config.mode.name,
                        placementMode = config.placementMode.name,
                        profileName = config.profile.name,
                        outputContractJson = Json.encodeToString(ContractRecord.serializer(), contract),
                        totemSoundId = config.bridge?.descriptor?.soundId ?: config.profile.totemSoundId,
                        bridgeDescriptorJson = config.bridge?.descriptor?.encode(),
                        bridgeSourceSessionId = config.bridge?.let { liminalDao.link(it.linkId)?.sourceSessionId },
                        startedAt = runtime.startedWall,
                        endedAt = endedWall,
                        conditioningCompleted = runtime.conditioningCompleted,
                        cuesFired = receipts.count { it.kind == "GHOST" && it.status == Delivery.EMITTED },
                        cuesDeferred = runtime.count(NightEventKind.GHOST_CUE_DEFERRED),
                        bookmarksCount = runtime.count(NightEventKind.USER_BOOKMARK),
                        outcome = (runtime.outcome ?: NightOutcome.COMPLETED).name,
                        practiceToken = token,
                    ),
                    runtime.events.mapIndexed { index, event ->
                        val isCue = event.kind in setOf(NightEventKind.GHOST_CUE_FIRED, NightEventKind.WBTB_WAKE, NightEventKind.CONDITIONING_PULSE)
                        val receipt = if (isCue) receipts.firstOrNull { it.at == event.atElapsed && it.pulse == event.pulseIndex && it.window == event.windowIndex } else null
                        if (receipt != null) receipts.remove(receipt)
                        LiminalEventEntity(
                            sessionId = 0L,
                            kind = event.kind.name,
                            cueUuid = receipt?.let { UUID.nameUUIDFromBytes("$token:${it.id}".toByteArray()).toString() },
                            deliveryStatus = receipt?.status?.name ?: if (isCue) "LEGACY_ATTEMPT" else null,
                            suppressionReason = receipt?.reason?.name,
                            atWall = runtime.wallTimeOf(event.atElapsed),
                            levelDb = event.levelDb,
                            windowIndex = event.windowIndex,
                            pulseIndex = event.pulseIndex,
                            audioMemoPath = event.audioMemo,
                            eventUuid = event.eventUuid ?: UUID.nameUUIDFromBytes("$token:${event.kind}:${event.atElapsed}:$index".toByteArray()).toString(),
                            phenomenonTag = event.phenomenonTag, originalTag = event.originalTag,
                            inputSource = event.inputSource, captureUncertaintyMs = event.captureUncertaintyMs,
                        )
                    } + receipts.map { item ->
                        val id = UUID.nameUUIDFromBytes("$token:${item.id}".toByteArray()).toString()
                        LiminalEventEntity(
                            sessionId = 0, kind = NightEventKind.OUTPUT_REPORT.name, atWall = runtime.wallTimeOf(item.at), windowIndex = item.window,
                            pulseIndex = item.pulse, eventUuid = id, cueUuid = id, deliveryStatus = item.status.name, suppressionReason = item.reason?.name, eventDetail = item.kind,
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
        runCatching { VoiceMemoStore.mutations.withLock { memos.deleteOrphans(liminalDao.allMemoPaths().toSet()) } }
            .onFailure { Log.w(TAG, "Could not sweep voice memos", it) }
    }

    /** The movement sensor runs exactly while the runtime says so (L4); idempotent both ways. */
    private fun syncSampling(runtime: NightRuntime) {
        val gate = gates.forNight(runtime.config)
        if (runtime.stillnessSampling && !runtime.isFinished && !runtime.outputs.quiet && !runtime.outputs.recording && clock.elapsedRealtime() >= runtime.outputs.protectedUntil && clock.elapsedRealtime() < runtime.outputs.cutoffElapsed) gate.beginSampling() else gate.stopSampling()
    }

    /** Outside the mutex; a cold background start may be refused and the next alarm attaches it. */
    private fun startService() {
        try {
            serviceLauncher.start()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Foreground service start deferred", e)
        }
    }

    // Stock transport has no qualified delivery receipts. A late legacy decline never starts audio.
    override fun onGhostTapDeclined(pulseIndex: Int) = Unit

    private fun resolveOutput(token: String, id: String, status: Delivery) {
        appScope.launch {
            mutex.withLock {
                val active = _night.value ?: return@withLock
                if (active.token != token || active.runtime.isFinished) return@withLock
                val rt = active.runtime
                val outputs = rt.outputs.resolve(id, status)
                if (outputs != rt.outputs) commit(token, rt.copy(outputs = outputs))
            }
        }
    }

    private fun stopCue() {
        synchronized(cueLock) {
            cueJob?.cancel()
            cueJob = null
        }
    }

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
        val eventUuid: String,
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
