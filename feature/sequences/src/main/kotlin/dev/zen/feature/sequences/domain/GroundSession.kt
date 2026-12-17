package dev.zen.feature.sequences.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest

enum class InputAuthority { ORDINARY, MANUAL_GROUND, WAVE_AUTO, REPEAT_WAIT }

@Serializable
enum class GroundMode { COUNT, BOUNDARY }

@Serializable
data class BoundaryHold(val block: Long, val round: Int, val step: Int)

fun String.groundHash() = MessageDigest.getInstance("SHA-256").digest(toByteArray()).joinToString("") { "%02x".format(it) }

@Serializable
data class GroundArm(val mode: GroundMode, val profile: GroundProfile, val resumeListening: Boolean, val planHash: String, val route: String) {
    fun encode() = Json.encodeToString(serializer(), this)
    companion object {
        fun decode(s: String) = runCatching { Json.decodeFromString(serializer(), s) }.getOrNull()
    }
}

fun StageSpec.groundAuthority(mode: GroundMode): InputAuthority = when {
    countsFromWave -> InputAuthority.WAVE_AUTO
    waveConfig != null -> InputAuthority.ORDINARY
    this is StageSpec.Count && mode == GroundMode.COUNT -> InputAuthority.MANUAL_GROUND
    this is StageSpec.Rounds && mode == GroundMode.BOUNDARY -> InputAuthority.REPEAT_WAIT
    else -> InputAuthority.ORDINARY
}

fun MeditationSequence.groundEstimate(mode: GroundMode) = stages.mapIndexed { index, stage ->
    val spec = stage.spec
    when (spec.groundAuthority(mode)) {
        InputAuthority.MANUAL_GROUND -> maxOf(spec.estimatedDuration().inWholeMilliseconds, (spec as StageSpec.Count).targetCount * maxOf(1200L, spec.minIntervalMs))

        InputAuthority.REPEAT_WAIT -> {
            spec as StageSpec.Rounds
            val finalStep = if (index == stages.lastIndex) spec.steps.lastOrNull()?.duration?.inWholeMilliseconds ?: 0L else 0L
            spec.roundDuration.inWholeMilliseconds * spec.rounds - finalStep
        }

        else -> 0L
    }
}.sum()

@Serializable
data class GroundSession(
    val arm: GroundArm,
    val profileHash: String,
    val repeats: Map<Int, BoundaryHold>,
    val pendingBoundaryHold: BoundaryHold? = null,
    val waiting: Boolean = false,
    val spent: Long = 0,
    val pauseSpent: Long = 0,
    val listeningSince: Long? = null,
    val listeningPaused: Boolean = false,
    val lastAccepted: Long? = null,
    val lastBeadAt: Long? = null,
    val suspended: Boolean = false,
) {
    companion object {
        const val LIMIT = 3600000L
        const val PAUSE_LIMIT = 300000L
        fun create(scaled: MeditationSequence, arm: GroundArm): GroundSession? {
            if (scaled.stages.toString().groundHash() != arm.planHash || scaled.groundEstimate(arm.mode) !in 1..LIMIT) return null
            val mapping = mutableMapOf<Int, BoundaryHold>()
            var index = 0
            for (stage in scaled.stages) {
                val spec = stage.spec
                if (spec is StageSpec.Rounds) {
                    for (round in 1..spec.rounds) {
                        for (step in 1..spec.steps.size) mapping[index++] = BoundaryHold(stage.id.value, round, step)
                        if (round < spec.rounds && spec.restBetween.isPositive()) index++
                    }
                } else {
                    index++
                }
            }
            return GroundSession(arm, Json.encodeToString(GroundProfile.serializer(), arm.profile).groundHash(), mapping)
        }
    }
    fun remaining(now: Long): Long {
        val elapsed = listeningSince?.let { (now - it).coerceAtLeast(0) } ?: 0L
        return minOf(LIMIT - spent, if (listeningPaused) PAUSE_LIMIT - pauseSpent else LIMIT) - elapsed
    }

    /** The open interval is persisted with its elapsed-realtime anchor. Recovery charges downtime conservatively. */
    fun checkpoint(rt: SessionRuntime, now: Long): GroundSession {
        val elapsed = listeningSince?.let { (now - it).coerceAtLeast(0) } ?: 0L
        val total = (spent + elapsed).coerceAtMost(LIMIT)
        val paused = (pauseSpent + if (listeningPaused) elapsed else 0L).coerceAtMost(PAUSE_LIMIT)
        val eligible = rt.authority() in setOf(InputAuthority.MANUAL_GROUND, InputAuthority.REPEAT_WAIT)
        val listen = eligible && !suspended && total < LIMIT && (!rt.isPaused || (arm.resumeListening && paused < PAUSE_LIMIT))
        val same = pendingBoundaryHold != null && rt.repeatIdentity() == pendingBoundaryHold
        return copy(
            spent = total,
            pauseSpent = paused,
            listeningSince = now.takeIf { listen },
            listeningPaused = rt.isPaused,
            pendingBoundaryHold = pendingBoundaryHold.takeIf { same },
            waiting = waiting && same,
        )
    }
}

fun SessionRuntime.repeatIdentity() = (cursor as? RuntimeCursor.InStage)?.let { ground?.repeats?.get(it.index) }

fun SessionRuntime.authority(): InputAuthority {
    val g = ground ?: return InputAuthority.ORDINARY
    val index = (cursor as? RuntimeCursor.InStage)?.index ?: return InputAuthority.ORDINARY
    val spec = plan.stages[index].spec
    if (g.arm.mode == GroundMode.BOUNDARY && repeatIdentity() != null && index < plan.stages.lastIndex && spec is StageSpec.Timed && spec.wave == null) return InputAuthority.REPEAT_WAIT
    return spec.groundAuthority(g.arm.mode)
}

fun SessionRuntime.groundStatus(): String? {
    val g = ground ?: return null
    return when {
        g.waiting -> if (g.listeningSince != null) "Waiting · Pair or tap Resume" else "Waiting · Tap Resume"
        g.suspended -> "Ground Key suspended · Use ordinary controls"
        g.spent >= GroundSession.LIMIT -> "Ground Key time used · Use ordinary controls"
        g.pendingBoundaryHold != null -> "Will wait at this step’s end"
        g.listeningSince == null -> "Ground Key off for this stage"
        isPaused -> "Pair to resume"
        authority() == InputAuthority.MANUAL_GROUND -> "Ground Key · Pair for one bead"
        else -> "Ground Key · Pair to wait at the next boundary"
    }
}
