package dev.zen.feature.sequences.domain

import dev.zen.core.common.RhythmPoint
import dev.zen.core.common.RhythmSignal
import dev.zen.core.database.entity.ArrivalAggregate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToLong

@Serializable
data class ArrivalObservation(
    val cycleMs: Long,
    val source: String,
    val coveragePct: Int,
    val capturedWall: Long,
) {
    init {
        require(cycleMs in 4000L..20000L && coveragePct in 0..100)
    }

    fun aggregate(id: String, kind: String, sessionId: Long? = null) = ArrivalAggregate(
        id = id,
        sessionId = sessionId,
        kind = kind,
        cycleMs = cycleMs,
        source = source,
        quality = if (source == "MOTION") "CANDIDATE" else "USER_ENTERED",
        coveragePct = coveragePct,
        capturedWall = capturedWall,
    )
}

/** Only accepted timing and an explicitly retained aggregate cross the start boundary. */
@Serializable
data class ArrivalPreludePlan(
    val inhaleMs: Long,
    val exhaleMs: Long,
    val modality: WaveModality,
    val retained: ArrivalObservation? = null,
) {
    val wave get() = PranicWaveConfig(inhaleMs, 0, exhaleMs, 0, 0f, 1f, modality)

    init {
        require(wave.isValid && wave.cycleMs in 4000L..20000L)
    }

    fun encode() = Json.encodeToString(serializer(), this)

    companion object {
        fun decode(value: String) = runCatching { Json.decodeFromString(serializer(), value) }.getOrNull()

        const val DURATION = 60_000L

        fun create(cycle: Long, inhaleShare: Double, modality: WaveModality, keep: ArrivalObservation? = null): ArrivalPreludePlan? {
            if (cycle !in 4000L..20000L || !inhaleShare.isFinite() || inhaleShare !in 0.0..1.0) return null
            val inhale = (cycle * inhaleShare).roundToLong()
            if (minOf(inhale, cycle - inhale) < PranicWaveRules.BREATH_MS_MIN) return null
            return ArrivalPreludePlan(inhale, cycle - inhale, modality, keep)
        }
    }
}

object ArrivalQualityGate {
    fun observed(samples: List<RhythmPoint>, interruptions: List<Long>, wall: Long): ArrivalObservation? = RhythmSignal.estimate(samples, interruptions)?.let { ArrivalObservation(it.cycleMs, "MOTION", it.coveragePct, wall) }

    fun marked(taps: List<Long>, wall: Long): ArrivalObservation? {
        if (taps.size != 5) return null
        val intervals = taps.zipWithNext { a, b -> b - a }.sorted()
        if (intervals.first() <= 0) return null
        val median = intervals[1] + (intervals[2] - intervals[1]) / 2
        return median.takeIf { it in 4000L..20000L }?.let { ArrivalObservation(it, "MARKED", 100, wall) }
    }
}
