package dev.zen.feature.sequences.domain

import java.time.Instant
import kotlin.time.Duration

@JvmInline
value class SequenceId(val value: Long) {
    val isNew: Boolean get() = value == 0L

    companion object {
        val NEW = SequenceId(0L)
    }
}

@JvmInline
value class StageId(val value: Long) {
    val isNew: Boolean get() = value == 0L

    companion object {
        val NEW = StageId(0L)
    }
}

data class Bell(
    /** Key in `BellCatalog`, e.g. `bowl_soft`. */
    val soundId: String,
    /** 1..3 overlapping strikes. */
    val strikes: Int = 1,
    val vibrate: Boolean = false,
    /** Jyoti-safe 2 s haptic swell before/with the bell, for practice with ears sealed. */
    val earsSealed: Boolean = false,
)

enum class StageKind {
    TIMED,
    COUNT,
    OPEN_HORIZON,

    /** A block of short timed steps repeated N times, expanded to Timed stages at Start. */
    ROUNDS,
}

/** One timed step inside a [StageSpec.Rounds] block; a blank [name] shows as "Step N". */
data class RoundStep(
    val name: String,
    val duration: Duration,
)

sealed interface StageSpec {
    val kind: StageKind

    data class Timed(
        val duration: Duration,
        /** Optional Organic Pranic Wave pacer (plan 0003 §1.2). */
        val wave: PranicWaveConfig? = null,
    ) : StageSpec {
        override val kind: StageKind get() = StageKind.TIMED
    }

    /** "Zero-Look Mala": advances on the Nth tap / Volume-Down click. */
    data class Count(
        val targetCount: Int,
        /** Tick every N counts; `0` disables milestone ticks. */
        val milestoneEvery: Int = 12,
        /** Refractory guard against double taps. */
        val minIntervalMs: Long = 3_000L,
        /** Optional Organic Pranic Wave pacer (plan 0003 §1.2). */
        val wave: PranicWaveConfig? = null,
        /** With a [wave], one bead is counted automatically per completed wave cycle; taps still count. */
        val autoCountFromWave: Boolean = false,
        /** Sadhana Depth `SHORT` target (plan 0003 §2.1); `null` uses [SadhanaScaler.defaultShortCount]. */
        val shortCount: Int? = null,
        /** Sadhana Depth `DEEP` target; `null` uses [SadhanaScaler.defaultDeepCount]. */
        val deepCount: Int? = null,
    ) : StageSpec {
        override val kind: StageKind get() = StageKind.COUNT
    }

    /** Paravastha: whisper once after [minimumDuration], then count up until the user bows out. */
    data class OpenHorizon(
        val minimumDuration: Duration,
        val horizonBell: Bell? = Bell(soundId = "bowl_soft", strikes = 1),
    ) : StageSpec {
        override val kind: StageKind get() = StageKind.OPEN_HORIZON
    }

    /**
     * Repeat: plays [steps] in order, [rounds] times, with an optional [restBetween] break between
     * rounds (none after the last). [stepBell] marks every change inside the block; the stage's own
     * end bell rings once the last round ends. Saved as one stage and expanded by [RoundsExpander]
     * into plain Timed stages when a sit starts, so the session engine only ever plays Timed stages.
     */
    data class Rounds(
        val steps: List<RoundStep>,
        val rounds: Int,
        val restBetween: Duration = Duration.ZERO,
        val stepBell: Bell = Bell(soundId = "bowl_soft"),
    ) : StageSpec {
        override val kind: StageKind get() = StageKind.ROUNDS

        /** One round's steps, without the break. */
        val roundDuration: Duration get() = steps.fold(Duration.ZERO) { acc, step -> acc + step.duration }

        /** Every round plus the breaks between them. */
        val totalDuration: Duration get() = roundDuration * rounds + restBetween * (rounds - 1).coerceAtLeast(0)
    }
}

data class Stage(
    val id: StageId,
    /** Blank means the UI shows "Stage N". */
    val name: String,
    val spec: StageSpec,
    /** Ignored on the last stage when it is Timed/Count; [MeditationSequence.finalBell] rings instead. */
    val endBell: Bell,
)

data class MeditationSequence(
    val id: SequenceId,
    val name: String,
    val stages: List<Stage>,
    val prepDuration: Duration,
    val startBell: Bell?,
    val finalBell: Bell,
    val sortOrder: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
    /** Stage openings step up the pitched bowl ladder (plan 0003 §2.2). */
    val harmonicProgression: Boolean = false,
)

/** The last stage's end is announced by the final bell unless it is open-ended. */
fun MeditationSequence.usesFinalBellForStage(index: Int): Boolean = index == stages.lastIndex && stages[index].spec !is StageSpec.OpenHorizon
