package dev.zen.feature.liminal.testing

import dev.zen.feature.liminal.domain.AccelSample
import dev.zen.feature.liminal.session.AccelerometerSource
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Records registration and replays synthetic traces into whoever is listening. */
class FakeAccelerometerSource(
    private val available: Boolean = true,
) : AccelerometerSource {
    private var listener: ((AccelSample) -> Unit)? = null
    var registrations = 0
        private set
    var unregistrations = 0
        private set

    val isRegistered: Boolean get() = listener != null

    override fun register(onSample: (AccelSample) -> Unit): Boolean {
        if (!available) return false
        registrations++
        listener = onSample
        return true
    }

    override fun unregister() {
        if (listener != null) unregistrations++
        listener = null
    }

    /** Delivers [trace] in order; samples sent while unregistered are dropped, as on a device. */
    fun emit(trace: List<AccelSample>) {
        trace.forEach { sample -> listener?.invoke(sample) }
    }
}

/** Synthetic accelerometer traces at `SENSOR_DELAY_NORMAL` (5 Hz), phone lying flat. */
object AccelTraces {
    const val G = 9.81f
    const val PERIOD_MS = 200L

    /** Lying still on a mattress: gravity on z plus sensor noise (σ ≈ 0.02 m/s²) and breathing sway. */
    fun stationary(fromElapsed: Long, durationMs: Long, seed: Int = 7): List<AccelSample> {
        val random = Random(seed)
        return (0 until (durationMs / PERIOD_MS).toInt()).map { i ->
            val t = fromElapsed + i * PERIOD_MS
            // Breathing lifts the mattress gently, ~0.25 Hz, a few hundredths of a m/s².
            val breath = 0.03f * sin(2 * Math.PI * 0.25 * (i * PERIOD_MS) / 1_000.0).toFloat()
            AccelSample(t, noise(random), noise(random), G + breath + noise(random))
        }
    }

    /**
     * Still, then a roll-over starting at [turnAtElapsed]: the phone tips ~60° over 2 s while the
     * mattress bounces (decaying ±1.5 m/s² jolts), then settles still in its new orientation.
     */
    fun tossAndTurn(fromElapsed: Long, durationMs: Long, turnAtElapsed: Long, seed: Int = 11): List<AccelSample> {
        val random = Random(seed)
        val turnMs = 2_000L
        return (0 until (durationMs / PERIOD_MS).toInt()).map { i ->
            val t = fromElapsed + i * PERIOD_MS
            val progress = ((t - turnAtElapsed).toFloat() / turnMs).coerceIn(0f, 1f)
            val tilt = Math.toRadians(60.0 * progress)
            val sinceTurn = t - turnAtElapsed
            val jolt =
                if (sinceTurn in 0..(turnMs + 1_000L)) {
                    1.5f * kotlin.math.exp(-sinceTurn / 1_500.0).toFloat() * (if (i % 2 == 0) 1f else -1f)
                } else {
                    0f
                }
            AccelSample(
                atElapsed = t,
                x = (G * sin(tilt)).toFloat() + noise(random),
                y = jolt + noise(random),
                z = (G * cos(tilt)).toFloat() + jolt + noise(random),
            )
        }
    }

    private fun noise(random: Random): Float = ((random.nextFloat() - 0.5f) * 0.07f)
}
