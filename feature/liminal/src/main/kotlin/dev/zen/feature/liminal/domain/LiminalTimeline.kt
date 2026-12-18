package dev.zen.feature.liminal.domain

import dev.zen.core.common.LateRemSlots
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Pure overnight schedule (plan 0002 §4.3). No Android, no clocks: every call takes `now` in
 * `elapsedRealtime`, and boundaries are anchored to their planned times, never to alarm delivery.
 */
object LiminalTimeline {
    fun returnInput(night: NightRuntime, now: Long, action: ReturnAction): NightRuntime {
        val state = night.anchor ?: return night
        if (night.isFinished || night.wakeAcknowledgedElapsed == null || now < night.wakeAcknowledgedElapsed ||
            state.decision in setOf(AnchorDecision.PRESET, AnchorDecision.PRESET_FALLBACK, AnchorDecision.NO_REBOUND) ||
            night.events.any { it.kind == NightEventKind.GHOST_CUE_FIRED }
        ) {
            return night
        }
        val updated = ReturnAnchorReducer.input(state, now, action, night.config.returnPolicy)
        val changed = night.copy(transitionSeq = night.transitionSeq + 1)
        return if (updated.decision == AnchorDecision.WAITING) changed.copy(anchor = updated) else applyAnchor(changed, updated)
    }

    fun finishObservation(night: NightRuntime, evidence: QuietEvidence?, now: Long): NightRuntime {
        val state = night.anchor ?: return night
        if (night.phase != NightPhase.OBSERVING_RETURN || state.blockStart == null) return night
        val next = if (now >= state.deadline) {
            ReturnAnchorReducer.fallback(state, night.config.returnPolicy.fallbackToPreset)
        } else {
            ReturnAnchorReducer.complete(
                state,
                evidence?.takeIf {
                    it.end <= now && now - it.end <= 30_000 &&
                        it.wrist == (night.config.placementMode == PlacementMode.NIGHTSTAND) &&
                        (!(it.wrist || it.settling) || night.config.returnPolicy.useWrist)
                },
            )
        }
        return applyAnchor(night.copy(transitionSeq = night.transitionSeq + 1), next)
    }

    private fun applyAnchor(night: NightRuntime, state: ReturnAnchor, keepNod: Boolean = false): NightRuntime {
        // Rebuild the whole pending schedule. A former window, sampling lead or end cannot survive.
        val base = night.copy(
            anchor = state,
            stillnessSampling = false,
            endsAtElapsed = null,
            pendingCues = if (keepNod) night.pendingCues.filter { it.kind == CueKind.NOD } else emptyList(),
            boundaries = emptyList(),
            phase = NightPhase.REM_WINDOWS,
        )
        if (state.chosen != null) return scheduleRebound(base, state.chosen)
        if (state.decision == AnchorDecision.NO_REBOUND) {
            val end = state.bridgeEnd + (night.config.wbtbReboundOffsets.maxOrNull()?.inWholeMilliseconds ?: 0L) + AFTERGLOW_MS
            return base.copy(endsAtElapsed = end, boundaries = listOf(NightBoundary(NightBoundaryKind.NIGHT_END, end)))
        }
        return base.copy(phase = NightPhase.OBSERVING_RETURN, boundaries = listOf(NightBoundary(NightBoundaryKind.RETURN_DEADLINE, state.deadline)))
    }

    /** Conditioning pulses after start, then lights-out at [CONDITIONING_MS]. */
    val CONDITIONING_OFFSETS_MS = listOf(15_000L, 60_000L, 105_000L, 150_000L)
    val CONDITIONING_MS = 180.seconds.inWholeMilliseconds
    const val CONDITIONING_BOOST_DB = 4f

    val LADDER_SPACING_MS = 90.seconds.inWholeMilliseconds
    val LADDER_STEPS_DB = listOf(0f, 0f, 0f)

    /** Wake bowl: up to three attempts over 45 s, at a fixed level; unanswered → passive fallback. */
    val WAKE_ATTEMPT_OFFSETS_MS = listOf(0L, 22_500L, 45_000L)
    val WAKE_BOOST_DB = listOf(10f, 10f, 10f)
    val WAKE_TIMEOUT_MS = 60.seconds.inWholeMilliseconds
    const val NOD_BOOST_DB = 4f

    /** The night completes by itself this long after its last planned cue. */
    val AFTERGLOW_MS = 30.minutes.inWholeMilliseconds

    /** A cue more than this late (process death, delayed alarm) is dropped, never played in a burst. */
    val LATE_TOLERANCE_MS = 60.seconds.inWholeMilliseconds

    /** Mattress placement: the movement sensor starts this long before a gated window (§5). */
    val STILLNESS_LEAD_MS = 6.minutes.inWholeMilliseconds

    /** How far a window slides when the sleeper is moving. */
    val DEFER_BY = 10.minutes

    /** After this many deferrals the window plays regardless. */
    const val MAX_DEFERRALS_PER_WINDOW = 3

    private const val MIN_DB = -54f
    private const val MAX_DB = 0f

    fun start(config: LiminalConfig, nowElapsed: Long, nowWall: Long): NightRuntime {
        val cutoff = config.contract.cutoff(nowWall)
        val outputs = NightOutputs(cutoff, nowElapsed + (cutoff - nowWall))
        if (config.contract.captureOnly) {
            val silent = config.copy(mode = LiminalMode.PASSIVE_TLR, runBedtimeConditioning = false, wristGate = false, bridge = null, returnPolicy = ReturnAnchorPolicy())
            return NightRuntime(
                silent, nowElapsed, nowWall, nowElapsed, NightPhase.SILENCE_GATE, emptyList(),
                listOf(NightBoundary(NightBoundaryKind.NIGHT_END, outputs.cutoffElapsed)), endsAtElapsed = outputs.cutoffElapsed, outputs = outputs,
            )
        }
        val floor = config.profile.whisperFloorDb
        val conditioning =
            if (config.runBedtimeConditioning) {
                CONDITIONING_OFFSETS_MS.mapIndexed { i, offset ->
                    PlannedCue(CueKind.CONDITIONING, nowElapsed + offset, level((config.bridge?.floorDb ?: floor) + CONDITIONING_BOOST_DB), pulseIndex = i)
                }
            } else {
                emptyList()
            }
        val sleepStart = if (config.runBedtimeConditioning) nowElapsed + CONDITIONING_MS else nowElapsed
        val boundaries = mutableListOf<NightBoundary>()
        if (config.runBedtimeConditioning) boundaries += NightBoundary(NightBoundaryKind.CONDITIONING_END, sleepStart)

        val laterCues: List<PlannedCue>
        var endsAt: Long? = null
        when (config.mode) {
            LiminalMode.PASSIVE_TLR -> {
                val gateEnd = sleepStart + config.silenceGate.inWholeMilliseconds
                val chosen = config.singleChimeSlot
                laterCues = if (chosen != null) {
                    val at = LateRemSlots.candidates(gateEnd, outputs.cutoffElapsed, STILLNESS_LEAD_MS)
                        .getOrNull(chosen.coerceIn(0, 2))
                    if (at == null) emptyList() else ghostWindows(config, listOf(at))
                } else {
                    val count = config.cueWindowCount.coerceIn(1, 3)
                    val slot = config.remWindowSpan.inWholeMilliseconds / count
                    ghostWindows(config, (0 until count).map { gateEnd + it * slot })
                }
                endsAt = laterCues.maxOfOrNull { it.atElapsed }?.plus(AFTERGLOW_MS) ?: outputs.cutoffElapsed
                boundaries += NightBoundary(NightBoundaryKind.SILENCE_GATE_END, gateEnd)
                boundaries += NightBoundary(NightBoundaryKind.NIGHT_END, endsAt)
            }

            LiminalMode.WBTB_CANWILD -> {
                val wakeAt = sleepStart + config.wbtbWakeAt.inWholeMilliseconds
                laterCues =
                    WAKE_ATTEMPT_OFFSETS_MS.mapIndexed { i, offset ->
                        PlannedCue(CueKind.WAKE, wakeAt + offset, level(floor + WAKE_BOOST_DB[i]), pulseIndex = i)
                    }
                boundaries += NightBoundary(NightBoundaryKind.SILENCE_GATE_END, wakeAt)
                boundaries += NightBoundary(NightBoundaryKind.WAKE_TIMEOUT, wakeAt + WAKE_TIMEOUT_MS)
            }
        }

        return withStillnessSample(
            NightRuntime(
                config = config,
                startedElapsed = nowElapsed,
                startedWall = nowWall,
                outputs = outputs,
                sleepStartElapsed = sleepStart,
                phase = if (config.runBedtimeConditioning) NightPhase.CONDITIONING else NightPhase.SILENCE_GATE,
                pendingCues = (conditioning + laterCues).sortedBy { it.atElapsed },
                boundaries = boundaries.sortedBy { it.atElapsed },
                endsAtElapsed = endsAt,
            ),
        )
    }

    /**
     * Whether [cue] must ask the stillness gate before it rings: the first pulse of a Ghost Chime
     * window that has not yet been deferred [MAX_DEFERRALS_PER_WINDOW] times. Later pulses of an
     * opened window always ring.
     */
    fun isGated(runtime: NightRuntime, cue: PlannedCue): Boolean = cue.kind == CueKind.GHOST &&
        cue.pulseIndex == 0 &&
        deferrals(runtime, cue.windowIndex) < MAX_DEFERRALS_PER_WINDOW

    fun deferrals(runtime: NightRuntime, windowIndex: Int?): Int = runtime.events.count {
        it.kind == NightEventKind.GHOST_CUE_DEFERRED && it.windowIndex == windowIndex
    }

    /**
     * Turns the gated cue [advanceDue] just returned into a deferral: no sound, a
     * `GHOST_CUE_DEFERRED` event in place of `GHOST_CUE_FIRED`, and that window and every later one
     * slid [by] (anchored to the planned time) so windows never overlap or swap order. The night's
     * end moves out if the last ladder would otherwise run into it.
     */
    fun defer(transition: NightTransition, by: Duration = DEFER_BY): NightTransition {
        val cue = transition.cue ?: return transition
        val night = transition.runtime
        if (!isGated(night, cue) || night.isFinished) return transition
        val window = cue.windowIndex ?: 0
        val byMs = by.inWholeMilliseconds
        val fired = night.events.lastOrNull()
        val events = if (fired?.kind == NightEventKind.GHOST_CUE_FIRED && fired.atElapsed == cue.atElapsed) night.events.dropLast(1) else night.events
        val cues =
            (night.pendingCues + cue)
                .map { if (it.kind == CueKind.GHOST && (it.windowIndex ?: 0) >= window) it.copy(atElapsed = it.atElapsed + byMs) else it }
                .sortedBy { it.atElapsed }
        var boundaries = night.boundaries
        var endsAt = night.endsAtElapsed
        val lastCue = cues.maxOfOrNull { it.atElapsed }
        if (endsAt != null && lastCue != null && lastCue + AFTERGLOW_MS > endsAt) {
            endsAt = lastCue + AFTERGLOW_MS
            boundaries = (boundaries.filterNot { it.kind == NightBoundaryKind.NIGHT_END } + NightBoundary(NightBoundaryKind.NIGHT_END, endsAt)).sortedBy { it.atElapsed }
        }
        val deferred =
            night.copy(
                pendingCues = cues,
                boundaries = boundaries,
                endsAtElapsed = endsAt,
                events = events + NightEvent(NightEventKind.GHOST_CUE_DEFERRED, cue.atElapsed, cue.levelDb, cue.windowIndex, cue.pulseIndex),
                stillnessSampling = false,
            )
        return NightTransition(withStillnessSample(deferred), null)
    }

    /**
     * Why this passive plan cannot be armed, or null when it can.
     * Empty and expired single-chime spans are a blocker, not a crash.
     */
    fun scheduleBlocker(config: LiminalConfig, nowElapsed: Long, nowWall: Long): String? {
        if (config.contract.captureOnly || config.mode != LiminalMode.PASSIVE_TLR) return null
        val cutoffElapsed = nowElapsed + (config.contract.cutoff(nowWall) - nowWall)
        val gateEnd = gateEndElapsed(config, nowElapsed)
        if (gateEnd >= cutoffElapsed) return "No chime fits before the cutoff. Move the cutoff later."
        val slot = config.singleChimeSlot ?: return null
        val at = LateRemSlots.candidates(gateEnd, cutoffElapsed, STILLNESS_LEAD_MS).getOrNull(slot.coerceIn(0, 2))
        return if (at == null) "That slot is after the cutoff. Choose another, or move the cutoff later." else null
    }

    /** Elapsed starts for First, Middle and Last. Null means that slot is past the cutoff. */
    fun chimeSlots(config: LiminalConfig, nowElapsed: Long, nowWall: Long): List<Long?> {
        val cutoffElapsed = nowElapsed + (config.contract.cutoff(nowWall) - nowWall)
        val gateEnd = gateEndElapsed(config, nowElapsed)
        return LateRemSlots.candidates(gateEnd, cutoffElapsed, STILLNESS_LEAD_MS)
    }

    private fun gateEndElapsed(config: LiminalConfig, nowElapsed: Long): Long {
        val sleepStart = if (config.runBedtimeConditioning) nowElapsed + CONDITIONING_MS else nowElapsed
        return sleepStart + config.silenceGate.inWholeMilliseconds
    }

    /** The next exact alarm, or `null` once finished. */
    fun nextBoundaryAt(runtime: NightRuntime): Long? {
        if (runtime.isFinished) return null
        val cue = runtime.pendingCues.firstOrNull()?.atElapsed
        val boundary = runtime.boundaries.firstOrNull()?.atElapsed
        return listOfNotNull(cue, boundary).minOrNull()
    }

    /**
     * Steps through everything due at [nowElapsed] in time order (phase changes before cues at the
     * same instant). Of the due cues, only the latest one still within [LATE_TOLERANCE_MS] rings;
     * earlier ones are counted as missed so an overdue catch-up never plays a burst.
     */
    fun advanceDue(runtime: NightRuntime, nowElapsed: Long): NightTransition {
        if (runtime.isFinished) return NightTransition(runtime, null)
        var night = runtime
        var candidate: PlannedCue? = null
        var missed = 0
        var changed = false

        while (!night.isFinished) {
            val boundary = night.boundaries.firstOrNull()?.takeIf { it.atElapsed <= nowElapsed }
            val cue = night.pendingCues.firstOrNull()?.takeIf { it.atElapsed <= nowElapsed }
            if (boundary == null && cue == null) break
            changed = true
            if (boundary != null && (cue == null || boundary.atElapsed <= cue.atElapsed)) {
                night = applyBoundary(night.copy(boundaries = night.boundaries.drop(1)), boundary)
                if (boundary.kind == NightBoundaryKind.WAKE_TIMEOUT && candidate?.kind == CueKind.WAKE) candidate = null
            } else if (cue != null) {
                night = night.copy(pendingCues = night.pendingCues.drop(1))
                // The window opened (or was missed): the evidence gathered for it is spent.
                if (cue.kind == CueKind.GHOST && cue.pulseIndex == 0) night = night.copy(stillnessSampling = false)
                candidate?.let { prior ->
                    missed++
                    night = night.copy(outputs = night.outputs.record(prior, Suppression.STALE, night.startedElapsed))
                }
                candidate = null
                if (nowElapsed - cue.atElapsed <= LATE_TOLERANCE_MS) {
                    candidate = cue
                } else {
                    missed++
                    night = night.copy(outputs = night.outputs.record(cue, NightOutputPolicy.reason(night, cue, nowElapsed, night.wallTimeOf(nowElapsed)) ?: Suppression.STALE, night.startedElapsed))
                }
            }
        }
        if (!changed) return NightTransition(runtime, null)
        if (night.isFinished) {
            if (candidate != null) missed++
            candidate = null
        }

        val event = candidate?.toEvent()
        night =
            night.copy(
                events = if (event != null) night.events + event else night.events,
                cuesMissed = night.cuesMissed + missed,
                transitionSeq = runtime.transitionSeq + 1,
            )
        return NightTransition(withStillnessSample(night), candidate)
    }

    /**
     * A single blind tap: acknowledges a ringing WBTB wake, otherwise bookmarks a phenomenon. While
     * the bedtime conditioning counts down nobody is dreaming yet, so a tap (from the phone screen or
     * the wrist) is ignored.
     */
    fun tap(runtime: NightRuntime, nowElapsed: Long): NightTapResult = when {
        !runtime.isFinished && runtime.outputs.quiet -> bookmark(runtime, nowElapsed)
        runtime.isFinished || runtime.phase == NightPhase.CONDITIONING -> NightTapResult(runtime, NightTapKind.IGNORED)
        runtime.phase == NightPhase.WBTB_WAKE -> NightTapResult(acknowledgeWake(runtime, nowElapsed), NightTapKind.WAKE_ACKNOWLEDGED)
        else -> bookmark(runtime, nowElapsed)
    }

    /**
     * Ends the night. Without an explicit [outcome] it is `COMPLETED` once every Ghost Chime has
     * been dealt with (played, missed or withheld), otherwise `CANCELLED`.
     */
    fun end(runtime: NightRuntime, nowElapsed: Long, outcome: NightOutcome? = null): NightRuntime {
        if (runtime.isFinished) return runtime
        val allCuesDone = runtime.endsAtElapsed != null && runtime.pendingCues.none { it.kind == CueKind.GHOST }
        return runtime.copy(
            phase = NightPhase.FINISHED,
            pendingCues = emptyList(),
            boundaries = emptyList(),
            stillnessSampling = false,
            endedElapsed = nowElapsed,
            outcome = outcome ?: if (allCuesDone) NightOutcome.COMPLETED else NightOutcome.CANCELLED,
            transitionSeq = runtime.transitionSeq + 1,
        )
    }

    private fun applyBoundary(night: NightRuntime, boundary: NightBoundary): NightRuntime = when (boundary.kind) {
        NightBoundaryKind.CONDITIONING_END ->
            night.copy(phase = NightPhase.SILENCE_GATE, conditioningCompleted = night.phase == NightPhase.CONDITIONING)

        NightBoundaryKind.SILENCE_GATE_END ->
            night.copy(phase = if (night.config.mode == LiminalMode.WBTB_CANWILD) NightPhase.WBTB_WAKE else NightPhase.REM_WINDOWS)

        NightBoundaryKind.WAKE_TIMEOUT -> {
            // Nobody answered: drop the wake and cue the rebound windows as if still asleep.
            val wakeStart = boundary.atElapsed - WAKE_TIMEOUT_MS
            val unanswered = night.copy(phase = NightPhase.REM_WINDOWS, pendingCues = emptyList())
            if (night.config.returnPolicy.observe) {
                applyAnchor(unanswered, ReturnAnchorReducer.fallback(ReturnAnchor(wakeStart), night.config.returnPolicy.fallbackToPreset))
            } else {
                scheduleRebound(unanswered, anchor = wakeStart)
            }
        }

        NightBoundaryKind.BRIDGE_END -> {
            val state = night.anchor
            if (state?.decision == AnchorDecision.WAITING) {
                applyAnchor(night, state.copy(decision = AnchorDecision.OBSERVING, automaticStart = true), keepNod = true)
            } else {
                night.copy(phase = NightPhase.REM_WINDOWS)
            }
        }

        NightBoundaryKind.RETURN_DEADLINE -> applyAnchor(
            night,
            ReturnAnchorReducer.fallback(requireNotNull(night.anchor), night.config.returnPolicy.fallbackToPreset),
        )

        NightBoundaryKind.NIGHT_END -> end(night, boundary.atElapsed).copy(transitionSeq = night.transitionSeq)

        NightBoundaryKind.STILLNESS_SAMPLE -> night.copy(stillnessSampling = true)
    }

    private fun acknowledgeWake(runtime: NightRuntime, nowElapsed: Long): NightRuntime {
        val nodAt = nowElapsed + runtime.config.wbtbBridgeDuration.inWholeMilliseconds
        val nod = PlannedCue(CueKind.NOD, nodAt, level(runtime.config.profile.whisperFloorDb + NOD_BOOST_DB))
        val bridge =
            runtime.copy(
                phase = NightPhase.WBTB_BRIDGE,
                wakeAcknowledgedElapsed = nowElapsed,
                pendingCues = runtime.pendingCues.filterNot { it.kind == CueKind.WAKE } + nod,
                boundaries = runtime.boundaries.filterNot { it.kind == NightBoundaryKind.WAKE_TIMEOUT } + NightBoundary(NightBoundaryKind.BRIDGE_END, nodAt),
                transitionSeq = runtime.transitionSeq + 1,
            )
        if (!runtime.config.returnPolicy.observe) return scheduleRebound(bridge, anchor = nodAt)
        return bridge.copy(
            pendingCues = if (runtime.config.returnPolicy.nod) listOf(nod) else emptyList(),
            anchor = ReturnAnchor(nodAt),
        )
    }

    /** Adds the WBTB Ghost Chime windows at `anchor + wbtbReboundOffsets` and the night's end. */
    private fun scheduleRebound(night: NightRuntime, anchor: Long): NightRuntime {
        val windows = ghostWindows(night.config, night.config.wbtbReboundOffsets.take(3).map { anchor + it.inWholeMilliseconds })
        val cues = (night.pendingCues + windows).sortedBy { it.atElapsed }
        val endsAt = (cues.maxOfOrNull { it.atElapsed } ?: anchor) + AFTERGLOW_MS
        return withStillnessSample(
            night.copy(
                pendingCues = cues,
                boundaries = (night.boundaries + NightBoundary(NightBoundaryKind.NIGHT_END, endsAt)).sortedBy { it.atElapsed },
                endsAtElapsed = endsAt,
            ),
        )
    }

    /**
     * Keeps at most one [NightBoundaryKind.STILLNESS_SAMPLE] pending: [STILLNESS_LEAD_MS] before the
     * next gated window, on mattress or wrist-gated nights only, and none while a sensor already listens.
     * The sensor therefore never runs through the silence gate, only in the minutes before a window.
     */
    private fun withStillnessSample(night: NightRuntime): NightRuntime {
        val others = night.boundaries.filterNot { it.kind == NightBoundaryKind.STILLNESS_SAMPLE }
        val next =
            night.pendingCues
                .takeIf { !night.isFinished && !night.stillnessSampling && night.config.sensesStillness }
                ?.firstOrNull { isGated(night, it) }
        val boundaries =
            if (next == null) {
                others
            } else {
                (others + NightBoundary(NightBoundaryKind.STILLNESS_SAMPLE, next.atElapsed - STILLNESS_LEAD_MS)).sortedBy { it.atElapsed }
            }
        return if (boundaries == night.boundaries) night else night.copy(boundaries = boundaries)
    }

    /**
     * Links voice memo [name] to the bookmark made at [bookmarkElapsed]. Unchanged when that
     * bookmark is gone or already has a memo. Only annotates the log, so `transitionSeq` stays.
     */
    fun attachMemo(runtime: NightRuntime, bookmarkElapsed: Long, name: String, eventUuid: String? = null): NightRuntime {
        val index =
            runtime.events.indexOfFirst {
                it.kind == NightEventKind.USER_BOOKMARK && it.atElapsed == bookmarkElapsed && it.eventUuid == eventUuid && it.audioMemo == null
            }
        if (index < 0) return runtime
        val events = runtime.events.toMutableList()
        events[index] = events[index].copy(audioMemo = name)
        return runtime.copy(events = events)
    }

    /** Records the bookmark and withholds the unplayed pulses of any window that has already begun. */
    private fun bookmark(runtime: NightRuntime, nowElapsed: Long): NightTapResult {
        val (withheld, kept) =
            runtime.pendingCues.partition { cue ->
                cue.kind == CueKind.GHOST && windowStart(cue) <= nowElapsed
            }
        val night =
            runtime.copy(
                pendingCues = kept,
                outputs = withheld.fold(runtime.outputs.shelter(nowElapsed)) { state, cue -> state.record(cue, Suppression.SHELTER, runtime.startedElapsed) },
                events = runtime.events + NightEvent(NightEventKind.USER_BOOKMARK, nowElapsed),
                pulsesCancelled = runtime.pulsesCancelled + withheld.size,
                transitionSeq = runtime.transitionSeq + 1,
            )
        // A window withheld before it opened never reaches [advanceDue]: its evidence is spent here.
        val listeningForIt = withheld.any { it.pulseIndex == 0 }
        val result = if (listeningForIt) withStillnessSample(night.copy(stillnessSampling = false)) else night
        return NightTapResult(returnInput(result, nowElapsed, ReturnAction.INPUT), NightTapKind.BOOKMARKED, withheld.size)
    }

    private fun ghostWindows(config: LiminalConfig, starts: List<Long>): List<PlannedCue> {
        val pulses = config.ladderPulsesPerWindow.coerceIn(1, LADDER_STEPS_DB.size)
        val base = config.bridge?.let { it.floorDb + it.boostDb } ?: (config.profile.whisperFloorDb + config.profile.cueBoostDb)
        return starts.flatMapIndexed { window, start ->
            (0 until pulses).map { p ->
                PlannedCue(CueKind.GHOST, start + p * LADDER_SPACING_MS, level(base + LADDER_STEPS_DB[p]), windowIndex = window, pulseIndex = p)
            }
        }
    }

    private fun windowStart(cue: PlannedCue): Long = cue.atElapsed - (cue.pulseIndex ?: 0) * LADDER_SPACING_MS

    private fun level(db: Float): Float = db.coerceIn(MIN_DB, MAX_DB)

    private fun PlannedCue.toEvent(): NightEvent? = when (kind) {
        CueKind.CONDITIONING -> NightEvent(NightEventKind.CONDITIONING_PULSE, atElapsed, levelDb, pulseIndex = pulseIndex)
        CueKind.GHOST -> NightEvent(NightEventKind.GHOST_CUE_FIRED, atElapsed, levelDb, windowIndex, pulseIndex)
        CueKind.WAKE -> NightEvent(NightEventKind.WBTB_WAKE, atElapsed, levelDb, pulseIndex = pulseIndex)
        CueKind.NOD -> null
    }
}
