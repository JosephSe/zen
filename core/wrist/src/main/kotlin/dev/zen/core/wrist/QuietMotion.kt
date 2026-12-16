package dev.zen.core.wrist

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.sqrt

data class MotionBracket(val start: Long, val end: Long, val samples: Int)

/** Keep only the peak dynamic acceleration in each requested 200 ms bin. */
class QuietMotion(private val start: Long, private val wrist: Boolean = false) {
    private var previous = start
    private var lastArrival = start
    private var invalid = false
    private var gravity: DoubleArray? = null
    private val readings = mutableListOf<Pair<Long, Double>>()

    @Synchronized
    fun add(sample: AccelSample, arrival: Long = sample.atElapsed) {
        val at = sample.atElapsed
        val dt = at - previous
        val value = doubleArrayOf(sample.x.toDouble(), sample.y.toDouble(), sample.z.toDouble())
        if (invalid || arrival - lastArrival !in 0..5000 || dt !in 0..5000 || at - start !in 0..BLOCK || value.any { !it.isFinite() }) {
            invalid = true
            return
        }
        val g = gravity ?: value.copyOf().also { gravity = it }
        previous = at
        lastArrival = arrival
        val alpha = 1 - exp(-dt / 1000.0)
        var squared = 0.0
        for (axis in g.indices) {
            g[axis] += alpha * (value[axis] - g[axis])
            val delta = value[axis] - g[axis]
            squared += delta * delta
        }
        if (at - start < WARMUP) return
        val dynamic = sqrt(squared) / 9.80665
        val last = readings.lastOrNull()
        if (last != null && (last.first - start) / 200 == (at - start) / 200) {
            readings[readings.lastIndex] = last.first to maxOf(last.second, dynamic)
        } else {
            readings.add(at to dynamic)
        }
    }

    @Synchronized
    fun evaluate(now: Long): MotionBracket? {
        if (invalid || now - previous !in 0..5000 || now - start !in 150_000L..BLOCK + 5000) return null
        val end = readings.lastOrNull()?.first ?: return null
        val first = readings.lastOrNull { it.first <= end - 120_000 }?.first ?: return null
        val values = readings.filter { it.first >= first }.map { it.second }.sorted()
        if (values.size < ceil((end - first) / 200.0 * 0.90) || values.last() > (if (wrist) 0.20 else 0.12)) return null
        if (values[ceil(values.size * 0.95).toInt() - 1] >= (if (wrist) 0.05 else 0.035)) return null
        return MotionBracket(first, end, values.size)
    }

    companion object {
        const val BLOCK = 180_000L
        const val WARMUP = 30_000L
    }
}

enum class PassiveEvidence { UNKNOWN, WORN, HR_SETTLING_PRESENT }

object PassiveSettling {
    fun evaluate(points: List<HrSample>, start: Long, now: Long, baseline: Float?, worn: Boolean): PassiveEvidence {
        if (!worn || now - start !in 0..QuietMotion.BLOCK) return PassiveEvidence.UNKNOWN
        val valid = points.filter { it.atElapsed in start..now && it.bpm.isFinite() && it.bpm > 0 }
            .distinctBy { it.atElapsed }.sortedBy { it.atElapsed }
        if (valid.isEmpty() || now - valid.last().atElapsed > 30_000) return PassiveEvidence.UNKNOWN
        if (baseline == null || !baseline.isFinite() || baseline <= 0 || valid.size < 12 ||
            valid.last().atElapsed - valid.first().atElapsed < 120_000
        ) {
            return PassiveEvidence.WORN
        }
        val sorted = valid.map { it.bpm }.sorted()
        val median = (sorted[sorted.size / 2] + sorted[(sorted.size - 1) / 2]) / 2
        return if (baseline - median >= maxOf(3f, baseline * 0.05f)) PassiveEvidence.HR_SETTLING_PRESENT else PassiveEvidence.WORN
    }
}
