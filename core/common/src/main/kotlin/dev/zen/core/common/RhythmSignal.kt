package dev.zen.core.common

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** Foreground samples in g, with elapsed hardware timestamps. Never serialized. */
data class RhythmPoint(val ms: Long, val x: Double, val y: Double, val z: Double) {
    fun axis(index: Int) = when (index) {
        0 -> x
        1 -> y
        else -> z
    }
    val length get() = sqrt(x * x + y * y + z * z)
}

data class RhythmEstimate(val cycleMs: Long, val coveragePct: Int)

/** A periodic motion candidate. An axis sign says nothing about the phase of a breath. */
object RhythmSignal {
    private const val RATE = 5
    private const val STEP = 40L
    private const val MARGIN = 2000L

    fun estimate(samples: List<RhythmPoint>, interruptions: List<Long> = emptyList()): RhythmEstimate? {
        if (samples.size < 400 || samples.size > 12_000) return null
        val origin = samples.first()
        val span = samples.last().ms - origin.ms
        if (span !in 20_000L..90_000L || samples.size * STEP < span * 0.9) return null
        val n = (span / STEP).toInt()
        val excluded = BooleanArray(n)
        fun mask(start: Long, end: Long = start) {
            val from = ((start - origin.ms - MARGIN) / STEP).coerceIn(0L, n.toLong()).toInt()
            val until = ((end - origin.ms + MARGIN) / STEP + 1).coerceIn(0L, n.toLong()).toInt()
            excluded.fill(true, from, until)
        }
        interruptions.forEach { mask(it) }
        var previous = origin
        for ((index, p) in samples.withIndex()) {
            if (!p.length.isFinite() || (index > 0 && p.ms <= previous.ms)) return null
            if (p.ms - previous.ms > 200) mask(previous.ms, p.ms)
            val dot = p.x * origin.x + p.y * origin.y + p.z * origin.z
            val displacement = RhythmPoint(0, p.x - origin.x, p.y - origin.y, p.z - origin.z).length
            val jump = RhythmPoint(0, p.x - previous.x, p.y - previous.y, p.z - previous.z).length
            if (abs(p.length - 1) > 0.10 || jump > 0.10 || displacement > 0.10 || dot < cos(PI / 18) * p.length * origin.length) mask(p.ms)
            previous = p
        }
        val bad = excluded.count { it }
        if (bad * 10 >= n) return null
        // Never correlate across a gap. Use the longest uninterrupted window.
        var first = 0
        var length = 0
        var run = 0
        for (i in excluded.indices) {
            run = if (excluded[i]) 0 else run + 1
            if (run > length) {
                length = run
                first = i - run + 1
            }
        }
        if (length < 500) return null
        val axes = Array(3) { DoubleArray(length / 5) }
        var right = 1
        // Interpolate at 25 Hz, then average five points per analysis sample.
        for (i in 0 until axes[0].size * 5) {
            val time = origin.ms + (first + i) * STEP
            while (samples[right].ms < time) right++
            val a = samples[right - 1]
            val b = samples[right]
            if (b.ms - a.ms > 200) return null
            val mix = (time - a.ms).toDouble() / (b.ms - a.ms)
            for (axis in axes.indices) axes[axis][i / 5] += (a.axis(axis) * (1 - mix) + b.axis(axis) * mix) / 5
        }
        val best = axes.mapNotNull(::analyze).maxByOrNull { it.second } ?: return null
        return RhythmEstimate(best.first, (100 * (n - bad)) / n)
    }

    private fun analyze(values: DoubleArray): Pair<Long, Double>? {
        val n = values.size
        val mean = values.average()
        val mid = (n - 1) / 2.0
        val slope = values.indices.sumOf { (it - mid) * (values[it] - mean) } / values.indices.sumOf { (it - mid) * (it - mid) }
        val centered = DoubleArray(n) { values[it] - mean - slope * (it - mid) }
        val filtered = DoubleArray(n)
        var band = 0.0
        var adjacent = 0.0
        var strongest = 0.0
        var dominant = 0.0
        // Windowed spectrum for signal quality and unwindowed band reconstruction.
        for (k in 1..(n / 2)) {
            val hz = k.toDouble() * RATE / n
            val omega = 2 * PI * k / n
            var re = 0.0
            var im = 0.0
            var wr = 0.0
            var wi = 0.0
            for (i in centered.indices) {
                val x = centered[i] * cos(omega * i)
                val y = centered[i] * sin(omega * i)
                val window = 0.5 - 0.5 * cos(2 * PI * i / (n - 1))
                re += x
                im += y
                wr += x * window
                wi += y * window
            }
            val power = wr * wr + wi * wi
            // Include bins that overlap the passband. At 90 s the 20 s cycle
            // falls halfway between bins 4 and 5. The lag and peaks enforce the duration bounds.
            val halfBin = RATE / (2.0 * n)
            if (hz + halfBin >= 0.05 && hz - halfBin <= 0.5) {
                band += power
                if (power > strongest) {
                    dominant = hz
                    strongest = power
                }
                for (i in filtered.indices) filtered[i] += 2 * (re * cos(omega * i) + im * sin(omega * i)) / n
            } else {
                adjacent += power
            }
        }
        if (band / (n * n) < 1e-9 || 10 * log10(band / adjacent.coerceAtLeast(1e-18)) < 6) return null
        val signal = filtered.copyOfRange(2 * RATE, n - 2 * RATE)
        val lags = 4 * RATE..minOf(20 * RATE, signal.size / 4)
        val lag = lags.filter { abs(dominant * it / RATE - 1) <= 0.18 }.maxByOrNull { correlation(signal, it) } ?: return null
        if (correlation(signal, lag) < 0.60) return null
        // Check successive maxima and minima independently, avoiding an arbitrary axis polarity.
        val intervals = listOf(1, -1).map { sign ->
            (1 until signal.lastIndex).filter { i ->
                signal[i] * sign > 0 && signal[i] * sign > signal[i - 1] * sign && signal[i] * sign >= signal[i + 1] * sign
            }.zipWithNext { a, b -> b - a }
        }.maxBy { it.size }
        if (intervals.size < 4) return null
        val avg = intervals.average()
        val cv = sqrt(intervals.sumOf { (it - avg) * (it - avg) } / intervals.size) / avg
        if (cv > 0.20 || abs(avg - lag) > lag * 0.10) return null
        val ms = (avg * 1000 / RATE).roundToLong()
        return if (ms in 4000L..20000L) ms to band else null
    }

    private fun correlation(x: DoubleArray, lag: Int): Double {
        var xy = 0.0
        var xx = 0.0
        var yy = 0.0
        for (i in lag until x.size) {
            val a = x[i]
            val b = x[i - lag]
            xy += a * b
            xx += a * a
            yy += b * b
        }
        return xy / sqrt(xx * yy).coerceAtLeast(1e-16)
    }
}
