package dev.zen.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Just-intonation snap of the pranic carrier onto a bell fundamental (plan 0006 J). */
object HarmonicLock {
    private val ratios = doubleArrayOf(1.0, 3.0 / 2.0, 4.0 / 3.0, 2.0)

    fun nearest(fundamentalHz: Double, freeHz: Double = fundamentalHz): Double {
        val candidates = ratios.flatMap { ratio -> listOf(fundamentalHz * ratio, fundamentalHz / ratio) }
            .filter { it in PcmWaveSynth.LOW_HZ..PcmWaveSynth.HIGH_HZ }
        return candidates.minByOrNull { abs(it - freeHz) } ?: freeHz.coerceIn(PcmWaveSynth.LOW_HZ, PcmWaveSynth.HIGH_HZ)
    }

    /**
     * 400 ms raised-cosine handoff from the wave tail into a bowl that continues the same phase.
     * Returns the joined PCM. Adjacent samples must stay under about −70 dBFS.
     */
    fun handoff(wave: ShortArray, bowl: ShortArray, sampleRate: Int = PcmWaveSynth.SAMPLE_RATE_HZ): ShortArray {
        val fade = (sampleRate * 0.4).toInt().coerceAtMost(minOf(wave.size, bowl.size))
        val out = ShortArray(wave.size + bowl.size - fade)
        wave.copyInto(out, 0, 0, wave.size - fade)
        for (i in 0 until fade) {
            val w = 0.5 - 0.5 * cos(PI * i / fade)
            val mixed = wave[wave.size - fade + i] * (1.0 - w) + bowl[i] * w
            out[wave.size - fade + i] = mixed.roundToInt().coerceIn(-32767, 32767).toShort()
        }
        bowl.copyInto(out, wave.size, fade, bowl.size)
        return out
    }

    fun stepDbfs(pcm: ShortArray): Double {
        var peak = 0
        for (i in 1 until pcm.size) peak = maxOf(peak, abs(pcm[i] - pcm[i - 1].toInt()))
        if (peak == 0) return -120.0
        return 20.0 * kotlin.math.log10(peak / 32768.0)
    }

    fun tone(hz: Double, ms: Int, sampleRate: Int = PcmWaveSynth.SAMPLE_RATE_HZ, phase: Double = 0.0): ShortArray {
        val n = sampleRate * ms / 1000
        val out = ShortArray(n)
        var p = phase
        val step = 2.0 * PI * hz / sampleRate
        for (i in out.indices) {
            out[i] = (sin(p) * 16000.0).roundToInt().toShort()
            p += step
        }
        return out
    }
}
