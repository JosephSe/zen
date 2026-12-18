package dev.zen.feature.sequences.domain

import dev.zen.core.audio.BellCatalog
import dev.zen.core.audio.ResonanceCatalog
import dev.zen.core.audio.ResonanceDescriptor
import dev.zen.core.common.CadenceDrift
import dev.zen.core.common.PranicWaveMath
import dev.zen.core.common.ReceiptLedger
import kotlin.math.abs
import kotlin.time.Duration

/** Immutable snapshot of what a session plays (plan §5.3). Embedded in the runtime so restore never needs Room. */
data class SessionPlan(
    val sequenceId: SequenceId,
    val sequenceName: String,
    val stages: List<Stage>,
    val prepDuration: Duration,
    val startBell: Bell?,
    val finalBell: Bell,
    /** The Sadhana Depth this plan was scaled to at Start (plan 0003 §2.1). */
    val depth: SadhanaDepth = SadhanaDepth.DAILY,
    val bridgeChoice: String? = null,
    /** Hold the black veil through the closing bowl's acoustic zero (plan 0006 Core H). */
    val tailResonance: Boolean = false,
) {
    init {
        require(stages.isNotEmpty()) { "A session needs at least one stage" }
    }

    val prepMs: Long get() = prepDuration.inWholeMilliseconds

    /** Sum of known durations: Timed durations plus OpenHorizon minimums (prep excluded). */
    val plannedMs: Long
        get() = stages.sumOf { stage ->
            when (val spec = stage.spec) {
                is StageSpec.Timed -> spec.duration.inWholeMilliseconds
                is StageSpec.OpenHorizon -> spec.minimumDuration.inWholeMilliseconds
                is StageSpec.Count -> 0L
                is StageSpec.Rounds -> spec.totalDuration.inWholeMilliseconds
            }
        }

    /** The bell that rings when stage [index] ends; the last stage always uses [finalBell]. */
    fun endBellFor(index: Int): Bell = if (index == stages.lastIndex) finalBell else stages[index].endBell

    // Resolve after depth scaling, harmonic progression and repeat expansion.
    val bridgeIndex: Int
        get() = if (bridgeChoice == ResonanceCatalog.LAST_OPEN) stages.indexOfLast { it.spec is StageSpec.OpenHorizon } else stages.lastIndex

    fun bridgeBowl(): ResonanceDescriptor? {
        if (bridgeChoice == null || bridgeIndex < 0) return null
        val source = when {
            bridgeChoice != ResonanceCatalog.LAST_OPEN -> bridgeChoice
            bridgeIndex == 0 -> startBell?.soundId
            else -> stages[bridgeIndex - 1].endBell.soundId
        }
        return ResonanceCatalog.bowls.find { it.sourceSoundId == source }
    }
}

/**
 * Snapshots this sequence for one sit, scaled to [depth], with the harmonic stage ladder applied
 * per saved stage and Repeat blocks unrolled into Timed stages ([RoundsExpander]). The stored
 * sequence is never changed.
 */
fun MeditationSequence.toSessionPlan(
    depth: SadhanaDepth = SadhanaDepth.DAILY,
    tailResonance: Boolean = false,
    roundCaps: Map<Long, Int> = emptyMap(),
): SessionPlan {
    val scaled = SadhanaScaler.scale(this, depth)
    val fitted =
        if (roundCaps.isEmpty()) {
            scaled
        } else {
            scaled.copy(
                stages = scaled.stages.map { stage ->
                    val cap = roundCaps[stage.id.value] ?: return@map stage
                    val spec = stage.spec as? StageSpec.Rounds ?: return@map stage
                    val rounds = cap.coerceIn(1, spec.rounds)
                    if (rounds == spec.rounds) stage else stage.copy(spec = spec.copy(rounds = rounds))
                },
            )
        }
    val played = HarmonicProgression.apply(fitted)
    return SessionPlan(
        sequenceId = id,
        sequenceName = name,
        stages = RoundsExpander.expand(played.stages),
        prepDuration = prepDuration,
        startBell = played.startBell,
        finalBell = finalBell,
        depth = depth,
        bridgeChoice = bridgeChoice,
        tailResonance = tailResonance,
    )
}

enum class SessionOutcome {
    COMPLETED,
    ENDED_EARLY,
    INTERRUPTED,
}

sealed interface RuntimeCursor {
    data object Preparing : RuntimeCursor

    data class InStage(
        val index: Int,
        val currentCount: Int = 0,
        val lastCountTapElapsed: Long? = null,
        /** Active stage ms of the last uncoalesced manual tap, so pauses do not break wave coalescing. */
        val lastManualTapActiveMs: Long? = null,
        val horizonReached: Boolean = false,
        /** Beads counted automatically from completed Pranic Wave cycles (`autoCountFromWave`). */
        val waveCyclesCounted: Int = 0,
    ) : RuntimeCursor

    data object Finished : RuntimeCursor

    /** Black afterglow until [untilElapsed], after the closing strike has reached digital zero. */
    data class Tail(val untilElapsed: Long) : RuntimeCursor
}

data class SessionRuntime(
    val plan: SessionPlan,
    val cursor: RuntimeCursor,
    val startedWall: Long,
    /** `elapsedRealtime` when the current prep or stage started (boundary-anchored, never "alarm delivery time"). */
    val cursorStartedElapsed: Long,
    val pausedAtElapsed: Long? = null,
    /** Paused ms accumulated within the current cursor phase. */
    val cursorPausedMs: Long = 0L,
    /** Exact meditated ms from prior stages (never includes prep, pauses or skipped remainders). */
    val accumulatedMeditatedMs: Long = 0L,
    val completedStages: Set<Int> = emptySet(),
    val skippedStages: Set<Int> = emptySet(),
    val totalBreathsCounted: Int = 0,
    /** Monotonic counter, incremented on every transition: the alarm idempotency key. */
    val transitionSeq: Int = 0,
    /** Set once [cursor] is [RuntimeCursor.Finished]. */
    val outcome: SessionOutcome? = null,
    /** Per-source high-water receipt ledger persisted atomically in the runtime snapshot (U3.2). */
    val receiptLedger: ReceiptLedger = ReceiptLedger(),
    /** Last `transitionSeq` whose boundary bell was claimed prior to playback (U3.2). */
    val claimedOutputSeq: Int? = null,
    val resonance: ResonanceDescriptor? = null,
    val arrival: ArrivalPreludePlan? = null,
    val arrivalConsumed: Boolean = false,
    val ground: GroundSession? = null,
    /** Manual inter-bead gaps in deciseconds, pauses already removed. */
    val beadGapsDs: List<Int> = emptyList(),
) {
    val isPaused: Boolean get() = pausedAtElapsed != null
    val arriving: Boolean get() = cursor == RuntimeCursor.Preparing && arrival != null && !arrivalConsumed
    val isFinished: Boolean get() = cursor == RuntimeCursor.Finished
}

enum class BoundaryKind {
    ARRIVAL_END,
    PREP_END,
    STAGE_END,
    HORIZON,

    /** A Pranic Wave cycle completes on an `autoCountFromWave` Count stage: one bead. */
    WAVE_CYCLE,
    TAIL_END,
}

/** The next exact alarm. [bell] may be `null` (a silent prep end still needs a wake-up to re-anchor). */
data class ScheduledBoundary(
    val atElapsed: Long,
    val bell: Bell?,
    val kind: BoundaryKind,
)

data class Transition(
    val runtime: SessionRuntime,
    val bell: Bell?,
    /** Latest bead feedback from wave-counted cycles, if any were due. */
    val feedback: TapFeedback? = null,
)

enum class TapFeedback {
    Bead,
    Milestone,
    StageComplete,
}

data class TapResult(
    val runtime: SessionRuntime,
    val feedback: TapFeedback?,
    val bell: Bell?,
)

data class EndResult(
    val runtime: SessionRuntime,
    val outcome: SessionOutcome,
    val bell: Bell?,
)

/**
 * Pure, deterministic session state machine (plan §5.3). Zero Android imports; every function
 * takes `nowElapsed` (`SystemClock.elapsedRealtime()`).
 */
object SessionTimeline {
    fun resumeWithBoundary(rt: SessionRuntime, now: Long): Transition {
        val g = rt.ground
        val resumed = resume(rt, now)
        if (g?.waiting != true) return Transition(resumed, null)
        return advanceDueTransitions(resumed.copy(ground = g.copy(waiting = false, pendingBoundaryHold = null)), now)
    }

    fun groundPair(rt: SessionRuntime, now: Long): Transition {
        val ignored = Transition(rt, null)
        val g = rt.ground ?: return ignored
        if (g.suspended || g.listeningSince == null || g.remaining(now) <= 0 || g.lastAccepted?.let { now - it < 1200 } == true) return ignored
        if (nextBoundary(rt)?.atElapsed?.let { it <= now + 50 } == true) return ignored
        val result = when {
            rt.isPaused && g.arm.resumeListening -> resumeWithBoundary(rt, now)

            rt.authority() == InputAuthority.MANUAL_GROUND -> {
                val tap = recordTap(rt, now)
                if (tap.feedback == null) return ignored
                Transition(tap.runtime, tap.bell, tap.feedback)
            }

            rt.authority() == InputAuthority.REPEAT_WAIT -> {
                val hold = if (g.pendingBoundaryHold == null) rt.repeatIdentity() else null
                Transition(rt.copy(ground = g.copy(pendingBoundaryHold = hold)), null)
            }

            else -> return ignored
        }
        return result.copy(runtime = result.runtime.copy(ground = result.runtime.ground?.copy(lastAccepted = now)))
    }

    /** A tap within this of a wave cycle's end is the breath that cycle counts (plan 0003 §1.2). */
    const val WAVE_TAP_WINDOW_MS = 1_500L

    fun start(plan: SessionPlan, nowElapsed: Long, nowWall: Long, arrival: ArrivalPreludePlan? = null): Transition {
        val base =
            SessionRuntime(
                plan = plan,
                cursor = RuntimeCursor.Preparing,
                arrival = arrival,
                startedWall = nowWall,
                cursorStartedElapsed = nowElapsed,
            )
        return if (arrival != null || plan.prepMs > 0) {
            Transition(base, bell = null)
        } else {
            Transition(base.enterStage(0, nowElapsed, paused = false), bell = plan.startBell)
        }
    }

    /** Active (unpaused) ms spent in the current prep or stage. */
    fun activeElapsedInCursor(rt: SessionRuntime, nowElapsed: Long): Long = ((rt.pausedAtElapsed ?: nowElapsed) - rt.cursorStartedElapsed - rt.cursorPausedMs).coerceAtLeast(0L)

    fun meditatedMs(rt: SessionRuntime, nowElapsed: Long): Long = rt.accumulatedMeditatedMs + if (rt.cursor is RuntimeCursor.InStage) activeElapsedInCursor(rt, nowElapsed) else 0L

    fun nextBoundary(rt: SessionRuntime): ScheduledBoundary? {
        if (rt.isPaused) return null
        val anchor = rt.cursorStartedElapsed + rt.cursorPausedMs
        if (rt.arriving) return ScheduledBoundary(anchor + ArrivalPreludePlan.DURATION, null, BoundaryKind.ARRIVAL_END)
        return when (val cursor = rt.cursor) {
            RuntimeCursor.Preparing -> ScheduledBoundary(anchor + rt.plan.prepMs, rt.plan.startBell, BoundaryKind.PREP_END)

            RuntimeCursor.Finished -> null

            is RuntimeCursor.Tail -> ScheduledBoundary(cursor.untilElapsed, null, BoundaryKind.TAIL_END)

            is RuntimeCursor.InStage ->
                when (val spec = rt.plan.stages[cursor.index].spec) {
                    is StageSpec.Timed -> ScheduledBoundary(anchor + spec.duration.inWholeMilliseconds, rt.plan.endBellFor(cursor.index), BoundaryKind.STAGE_END)

                    // Plans unroll Repeat blocks; a stray one simply plays as one timed stage.
                    is StageSpec.Rounds -> ScheduledBoundary(anchor + spec.totalDuration.inWholeMilliseconds, rt.plan.endBellFor(cursor.index), BoundaryKind.STAGE_END)

                    is StageSpec.OpenHorizon ->
                        if (cursor.horizonReached) {
                            null
                        } else {
                            ScheduledBoundary(anchor + spec.minimumDuration.inWholeMilliseconds, spec.horizonBell, BoundaryKind.HORIZON)
                        }

                    is StageSpec.Count ->
                        if (spec.countsFromWave) {
                            val cycleEnd = PranicWaveMath.cycleEndMs(spec.wave?.toTiming() ?: return null, cursor.waveCyclesCounted)
                            val completes = cursor.currentCount + 1 >= spec.targetCount
                            ScheduledBoundary(anchor + cycleEnd, if (completes) rt.plan.endBellFor(cursor.index) else null, BoundaryKind.WAVE_CYCLE)
                        } else {
                            null
                        }
                }
        }
    }

    /** The Pranic Wave of the current stage, if it has one (the wave plays in active stage time). */
    fun activeWave(rt: SessionRuntime): PranicWaveConfig? {
        if (rt.arriving) return rt.arrival?.wave
        val cursor = rt.cursor as? RuntimeCursor.InStage ?: return null
        return rt.plan.stages[cursor.index].spec.waveConfig
    }

    /**
     * Steps through every boundary already due (e.g. after Doze or process death), anchoring each
     * new phase at its exact boundary time, and returns only the latest non-null bell.
     */
    fun advanceDueTransitions(rt: SessionRuntime, nowElapsed: Long): Transition {
        var current = rt
        var bell: Bell? = null
        var feedback: TapFeedback? = null
        while (true) {
            val boundary = nextBoundary(current) ?: break
            if (nowElapsed < boundary.atElapsed) break
            // A wave cycle rings only if its bead really ends the stage (a tap may have taken that breath).
            var stepBell = boundary.bell
            current =
                when (boundary.kind) {
                    BoundaryKind.ARRIVAL_END -> current.consumeArrival(boundary.atElapsed)

                    BoundaryKind.PREP_END -> current.enterStage(0, boundary.atElapsed, paused = false).bump()

                    BoundaryKind.STAGE_END -> {
                        val index = (current.cursor as RuntimeCursor.InStage).index
                        val activeMs = boundary.atElapsed - current.cursorStartedElapsed - current.cursorPausedMs
                        val ground = current.ground
                        if (ground?.pendingBoundaryHold != null && current.repeatIdentity() == ground.pendingBoundaryHold && current.authority() == InputAuthority.REPEAT_WAIT) {
                            stepBell = null
                            current.copy(pausedAtElapsed = boundary.atElapsed, ground = ground.copy(waiting = true)).bump()
                        } else {
                            current.leaveStage(index, activeMs, skipped = false, atElapsed = boundary.atElapsed, paused = false)
                        }
                    }

                    BoundaryKind.HORIZON -> {
                        val cursor = current.cursor as RuntimeCursor.InStage
                        current.copy(cursor = cursor.copy(horizonReached = true)).bump()
                    }

                    BoundaryKind.TAIL_END -> current.copy(cursor = RuntimeCursor.Finished).bump()

                    BoundaryKind.WAVE_CYCLE -> {
                        val bead = current.countWaveCycle(boundary.atElapsed)
                        bead.feedback?.let { feedback = it }
                        stepBell = bead.bell
                        bead.runtime
                    }
                }
            if (stepBell != null) bell = stepBell
        }
        return Transition(current, bell, feedback)
    }

    fun recordTap(rt: SessionRuntime, nowElapsed: Long): TapResult {
        val ignored = TapResult(rt, feedback = null, bell = null)
        val cursor = rt.cursor as? RuntimeCursor.InStage ?: return ignored
        val spec = rt.plan.stages[cursor.index].spec as? StageSpec.Count ?: return ignored
        if (rt.isPaused) return ignored
        val lastTap = cursor.lastCountTapElapsed ?: rt.ground?.lastBeadAt
        if (rt.authority() == InputAuthority.WAVE_AUTO) return ignored
        val guard = if (rt.authority() == InputAuthority.MANUAL_GROUND) maxOf(1200L, spec.minIntervalMs) else spec.minIntervalMs
        if (lastTap != null && nowElapsed - lastTap < guard) return ignored
        val activeMs = activeElapsedInCursor(rt, nowElapsed)
        // The breath the wave has just counted, tapped a moment late: already a bead.
        val lastCycleActiveMs = lastWaveCycleEndActiveMs(cursor, spec)
        if (lastCycleActiveMs != null && activeMs - lastCycleActiveMs in 0L..waveTapWindow(spec, cursor.waveCyclesCounted - 1)) {
            return ignored
        }

        val tap = rt.countBead(cursor, spec, nowElapsed, activeMs, fromWave = false)
        val ground = tap.runtime.ground ?: return tap
        return tap.copy(runtime = tap.runtime.copy(ground = ground.copy(lastBeadAt = nowElapsed)))
    }

    fun pause(rt: SessionRuntime, nowElapsed: Long): SessionRuntime = if (rt.isPaused || rt.isFinished || rt.cursor is RuntimeCursor.Tail) rt else rt.copy(pausedAtElapsed = nowElapsed)

    fun resume(rt: SessionRuntime, nowElapsed: Long): SessionRuntime {
        val pausedAt = rt.pausedAtElapsed ?: return rt
        return rt.copy(pausedAtElapsed = null, cursorPausedMs = rt.cursorPausedMs + (nowElapsed - pausedAt).coerceAtLeast(0L))
    }

    /**
     * Leaves the current prep or stage now. Time actually sat counts as meditated; the skipped
     * remainder does not. An OpenHorizon stage past its horizon counts as completed. If a boundary
     * was already due, that natural transition is the skip.
     */
    fun skip(rt: SessionRuntime, nowElapsed: Long): Transition {
        if (rt.isFinished) return Transition(rt, null)
        val due = advanceDueTransitions(rt, nowElapsed)
        if (due.runtime.transitionSeq != rt.transitionSeq && !due.runtime.isSameStageAs(rt)) return due
        // Breaths the wave already finished are counted; the skip still leaves the stage.
        return skipNow(due.runtime, nowElapsed)
    }

    private fun SessionRuntime.consumeArrival(at: Long) = copy(
        arrivalConsumed = true,
        cursorStartedElapsed = at,
        cursorPausedMs = 0,
        pausedAtElapsed = if (isPaused) at else null,
    ).bump()

    private fun skipNow(rt: SessionRuntime, nowElapsed: Long): Transition {
        if (rt.arriving) {
            val prep = rt.consumeArrival(nowElapsed)
            return if (prep.plan.prepMs == 0L) skipNow(prep, nowElapsed) else Transition(prep, null)
        }
        if (rt.isFinished) return Transition(rt, null)
        return when (val cursor = rt.cursor) {
            RuntimeCursor.Preparing -> Transition(rt.enterStage(0, nowElapsed, paused = rt.isPaused).bump(), rt.plan.startBell)

            RuntimeCursor.Finished, is RuntimeCursor.Tail -> Transition(rt, null)

            is RuntimeCursor.InStage -> {
                val spec = rt.plan.stages[cursor.index].spec
                val completed = spec is StageSpec.OpenHorizon && cursor.horizonReached
                val next = rt.leaveStage(cursor.index, activeElapsedInCursor(rt, nowElapsed), skipped = !completed, atElapsed = nowElapsed, paused = rt.isPaused)
                Transition(next, rt.plan.endBellFor(cursor.index))
            }
        }
    }

    /**
     * Bows out. On a final OpenHorizon stage whose minimum has passed (or is zero) this is a
     * `COMPLETED` sit with the final bell; otherwise `ENDED_EARLY` and silent.
     */
    fun end(rt: SessionRuntime, nowElapsed: Long): EndResult {
        if (rt.isFinished) return EndResult(rt, rt.outcome ?: SessionOutcome.ENDED_EARLY, bell = null)
        val due = advanceDueTransitions(rt, nowElapsed)
        val current = due.runtime
        if (current.cursor is RuntimeCursor.Tail) {
            return EndResult(current.copy(cursor = RuntimeCursor.Finished).bump(), current.outcome ?: SessionOutcome.COMPLETED, null)
        }
        if (current.isFinished) return EndResult(current, current.outcome ?: SessionOutcome.COMPLETED, due.bell)

        val cursor = current.cursor
        val activeMs = if (cursor is RuntimeCursor.InStage) activeElapsedInCursor(current, nowElapsed) else 0L
        val inStage = cursor as? RuntimeCursor.InStage
        val completedStageIndex =
            inStage?.index?.takeIf { idx ->
                idx == current.plan.stages.lastIndex &&
                    current.plan.stages[idx].spec is StageSpec.OpenHorizon &&
                    inStage.horizonReached
            }
        val completesOpenHorizon = completedStageIndex != null
        val outcome = if (completesOpenHorizon) SessionOutcome.COMPLETED else SessionOutcome.ENDED_EARLY
        val completed = if (completedStageIndex != null) current.completedStages + completedStageIndex else current.completedStages
        val finished =
            current
                .copy(
                    cursor = RuntimeCursor.Finished,
                    accumulatedMeditatedMs = current.accumulatedMeditatedMs + activeMs,
                    completedStages = completed,
                    pausedAtElapsed = null,
                    outcome = outcome,
                ).bump()
        return EndResult(finished, outcome, if (completesOpenHorizon) current.plan.finalBell else null)
    }

    private fun SessionRuntime.bump(): SessionRuntime = copy(transitionSeq = transitionSeq + 1)

    /** True when [other] and this runtime sit in the same stage (only wave beads happened in between). */
    private fun SessionRuntime.isSameStageAs(other: SessionRuntime): Boolean {
        val mine = cursor as? RuntimeCursor.InStage ?: return false
        val theirs = other.cursor as? RuntimeCursor.InStage ?: return false
        return mine.index == theirs.index
    }

    /** One wave-counted bead at the exact cycle end [atElapsed]. */
    private fun SessionRuntime.countWaveCycle(atElapsed: Long): TapResult {
        val cursor = this.cursor as RuntimeCursor.InStage
        val spec = plan.stages[cursor.index].spec as StageSpec.Count
        val activeMs = (atElapsed - cursorStartedElapsed - cursorPausedMs).coerceAtLeast(0L)
        val cycled = cursor.copy(waveCyclesCounted = cursor.waveCyclesCounted + 1)
        // A hand tap just before this cycle ended, or while its alarm was overdue, already counted
        // this breath: the cycle moves on without a second bead. Measured in active stage time so pauses never break it.
        val manualTapActiveMs = cursor.lastManualTapActiveMs
        val tappedThisBreath =
            manualTapActiveMs != null &&
                abs(activeMs - manualTapActiveMs) <= waveTapWindow(spec, cursor.waveCyclesCounted)
        if (tappedThisBreath) return TapResult(copy(cursor = cycled.copy(lastManualTapActiveMs = null)).bump(), feedback = null, bell = null)
        return countBead(cycled, spec, atElapsed, activeMs, fromWave = true)
    }

    /** Active stage ms when the last wave cycle counted in this stage ended; `null` before the first. */
    private fun lastWaveCycleEndActiveMs(cursor: RuntimeCursor.InStage, spec: StageSpec.Count): Long? {
        val timing = spec.wave?.toTiming() ?: return null
        if (!spec.countsFromWave || cursor.waveCyclesCounted == 0) return null
        return PranicWaveMath.cycleEndMs(timing, cursor.waveCyclesCounted - 1)
    }

    /** How near a cycle's end a tap still counts as that breath: [WAVE_TAP_WINDOW_MS], at most half the cycle. */
    private fun waveTapWindow(spec: StageSpec.Count, cycle: Int): Long {
        val timing = spec.wave?.toTiming() ?: return 0L
        return minOf(WAVE_TAP_WINDOW_MS, PranicWaveMath.cycleDurationMs(timing, cycle.coerceAtLeast(0)) / 2)
    }

    /**
     * Counts one bead (a tap, or a completed wave cycle [fromWave]). A wave bead also sets the
     * refractory anchor, so a habitual tap for the same breath is not counted twice.
     */
    private fun SessionRuntime.countBead(cursor: RuntimeCursor.InStage, spec: StageSpec.Count, atElapsed: Long, activeMs: Long, fromWave: Boolean): TapResult {
        val count = cursor.currentCount + 1
        val gap = if (!fromWave && !spec.autoCountFromWave && spec.targetCount >= 8 && cursor.lastManualTapActiveMs != null) {
            ((activeMs - cursor.lastManualTapActiveMs) / 100L).toInt().coerceIn(0, 65_535)
        } else {
            null
        }
        val counted = copy(
            totalBreathsCounted = totalBreathsCounted + 1,
            beadGapsDs = if (gap == null) beadGapsDs else (beadGapsDs + gap).take(CadenceDrift.MAX_BEADS - 1),
        )
        if (count < spec.targetCount) {
            val feedback = if (spec.milestoneEvery > 0 && count % spec.milestoneEvery == 0) TapFeedback.Milestone else TapFeedback.Bead
            val next =
                counted.copy(
                    cursor =
                    cursor.copy(
                        currentCount = count,
                        lastCountTapElapsed = atElapsed,
                        lastManualTapActiveMs = if (fromWave) cursor.lastManualTapActiveMs else activeMs,
                    ),
                )
            return TapResult(if (fromWave) next.bump() else next, feedback, bell = null)
        }
        val next = counted.leaveStage(cursor.index, activeMs, skipped = false, atElapsed = atElapsed, paused = false)
        return TapResult(next, TapFeedback.StageComplete, plan.endBellFor(cursor.index))
    }

    private fun SessionRuntime.enterStage(index: Int, atElapsed: Long, paused: Boolean): SessionRuntime {
        val spec = plan.stages[index].spec
        val reached = spec is StageSpec.OpenHorizon && spec.minimumDuration <= Duration.ZERO
        return copy(
            cursor = RuntimeCursor.InStage(index, horizonReached = reached),
            resonance = if (index == plan.bridgeIndex) plan.bridgeBowl() else resonance,
            cursorStartedElapsed = atElapsed,
            cursorPausedMs = 0L,
            pausedAtElapsed = if (paused) atElapsed else null,
        )
    }

    private fun SessionRuntime.leaveStage(index: Int, activeMs: Long, skipped: Boolean, atElapsed: Long, paused: Boolean): SessionRuntime {
        val accounted =
            copy(
                accumulatedMeditatedMs = accumulatedMeditatedMs + activeMs.coerceAtLeast(0L),
                completedStages = if (skipped) completedStages else completedStages + index,
                skippedStages = if (skipped) skippedStages + index else skippedStages,
            )
        val next = index + 1
        val moved =
            if (next > plan.stages.lastIndex) {
                val until = atElapsed + BellCatalog.acousticZeroMs(plan.finalBell.soundId) + BellCatalog.TAIL_SILENCE_MS
                if (!skipped && plan.tailResonance) {
                    accounted.copy(cursor = RuntimeCursor.Tail(until), pausedAtElapsed = null, outcome = SessionOutcome.COMPLETED)
                } else {
                    accounted.copy(cursor = RuntimeCursor.Finished, pausedAtElapsed = null, outcome = SessionOutcome.COMPLETED)
                }
            } else {
                accounted.enterStage(next, atElapsed, paused)
            }
        return moved.bump()
    }
}
