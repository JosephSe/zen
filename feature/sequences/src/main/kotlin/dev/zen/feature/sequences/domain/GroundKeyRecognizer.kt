package dev.zen.feature.sequences.domain

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

/** Acceleration in g. Only the aggregate profile can be serialized. */
data class GroundSample(val ms: Long, val x: Double, val y: Double, val z: Double) {
    val magnitude get() = sqrt(x * x + y * y + z * z)
    fun difference(other: GroundSample) = GroundSample(ms, x - other.x, y - other.y, z - other.z).magnitude
}

data class Impact(val at: Long, val peak: Double, val width: Long)
data class KnockPair(val first: Impact, val second: Impact)

@Serializable
data class GroundProfile(val threshold: Double, val peak: Double, val width: Long, val noise: Double, val ringingMs: Long = 300) {
    init {
        require(threshold >= 0.015 && peak >= threshold && peak >= 3 * noise && noise >= 0 && width in 10..80 && ringingMs in 300..1700)
    }
    fun matches(hit: Impact) = hit.peak in max(threshold, peak * 0.4)..peak * 2.5 && hit.width.toDouble() in width * 0.5..width * 2.0
}

private fun List<Double>.median() = sorted()[size / 2]

object GroundCalibration {
    fun threshold(baseline: List<Double>): Double? {
        if (baseline.size < 400) return null
        val center = baseline.median()
        val mad = baseline.map { abs(it - center) }.median()
        return max(0.015, 6 * mad).takeIf { baseline.max() < it }
    }

    fun fit(threshold: Double, examples: List<KnockPair>, noise: Double): GroundProfile? {
        if (examples.size != 5 || !noise.isFinite() || noise < 0) return null
        val hits = examples.flatMap { listOf(it.first, it.second) }
        if (hits.minOf { it.peak } < 3 * noise) return null
        val peak = hits.map { it.peak }.median()
        val width = hits.map { it.width }.sorted()[5]
        val profile = runCatching { GroundProfile(threshold, peak, width, noise) }.getOrNull() ?: return null
        return profile.takeIf { hits.all(profile::matches) }
    }
}

/** Streaming, constant-space recognizer. A candidate cannot commit before its third-hit exclusion window. */
class GroundKeyRecognizer(private val threshold: Double, private val profile: GroundProfile? = null) {
    var suspended = false
        private set
    var rejected = 0
        private set
    var level = 0.0
        private set
    private var origin: GroundSample? = null
    private var last: GroundSample? = null
    private var filtered = GroundSample(0, 0.0, 0.0, 0.0)
    private var start = 0L
    private var samples = 0
    private var motion: Long? = null
    private var onset: Long? = null
    private var peak = 0.0
    private var first: Impact? = null
    private var pair: KnockPair? = null
    private var blockedUntil = 0L

    fun mask(until: Long) {
        blockedUntil = max(blockedUntil, until)
        onset = null
        first = null
        pair = null
        motion = null
        last = null
        level = 0.0
    }

    private fun reject(now: Long) {
        rejected++
        mask(now + 400)
        if (rejected >= 5) suspended = true
    }

    fun push(p: GroundSample): KnockPair? {
        if (suspended || p.ms < blockedUntil) return null
        val base = origin ?: p.also { origin = it }
        val prev = last
        last = p
        val dot = p.x * base.x + p.y * base.y + p.z * base.z
        if (!p.magnitude.isFinite() || p.magnitude !in 0.75..1.25 || p.z < 0.9 || dot < cos(8 * PI / 180) * base.magnitude * p.magnitude) {
            suspended = true
            return null
        }
        if (prev == null) {
            filtered = GroundSample(p.ms, 0.0, 0.0, 0.0)
            start = p.ms
            samples = 0
            return null
        }
        val dt = p.ms - prev.ms
        samples++
        if (dt !in 1..100 || (p.ms - start >= 250 && samples * 1000L < (p.ms - start) * 80)) {
            suspended = true
            return null
        }
        val alpha = 1 / (1 + 2 * PI * 8 * dt / 1000)
        filtered = GroundSample(p.ms, alpha * (filtered.x + p.x - prev.x), alpha * (filtered.y + p.y - prev.y), alpha * (filtered.z + p.z - prev.z))
        level = filtered.magnitude
        if (p.difference(base) > 0.12 || level >= threshold) {
            val since = motion ?: p.ms.also { motion = it }
            if (p.ms - since >= 400) suspended = true
        } else {
            motion = null
        }
        if (suspended) return null
        val pending = pair
        if (pending != null && p.ms > pending.second.at + 120 && onset == null) {
            mask(p.ms + 400)
            return pending
        }
        if (level >= threshold) {
            if (onset == null) {
                onset = p.ms
                peak = 0.0
            }
            peak = max(peak, level)
            return null
        }
        val at = onset ?: return null
        onset = null
        val hit = Impact(at, peak, p.ms - at)
        if (hit.width !in 10..80 || pending != null || profile?.matches(hit) == false) {
            reject(p.ms)
            return null
        }
        val before = first
        if (before == null || at - before.at > 300) {
            first = hit
        } else if (at - before.at in 140..300 && hit.peak / before.peak in 0.4..2.5) {
            pair = KnockPair(before, hit)
        } else {
            reject(p.ms)
        }
        return null
    }
}
