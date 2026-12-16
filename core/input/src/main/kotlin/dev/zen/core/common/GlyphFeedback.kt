package dev.zen.core.common

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

/** Resolve against this device. Never substitute full-power pulses for an unsupported ramp. */
fun Vibrator.glyphEffect(tag: PhenomenonTag): VibrationEffect? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK) &&
        (tag == PhenomenonTag.VIBRATIONS || tag == PhenomenonTag.LUCID_DREAM)
    ) {
        val flutter = tag == PhenomenonTag.VIBRATIONS
        return VibrationEffect.startComposition().apply {
            repeat(if (flutter) 3 else 2) { index ->
                val gap = if (index == 0) {
                    0
                } else if (flutter) {
                    45
                } else {
                    100
                }
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, if (flutter) 0.22f else 0.30f, gap)
            }
        }.compose()
    }
    if (!hasAmplitudeControl()) return null
    val pattern = tag.motif()
    return VibrationEffect.createWaveform(pattern.map { it.durationMs }.toLongArray(), pattern.map { it.amplitude }.toIntArray(), -1)
}
