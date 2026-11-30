package dev.zen.feature.sequences.data

import dev.zen.core.audio.BellCue
import dev.zen.feature.sequences.domain.Bell

fun Bell.toCue(): BellCue = BellCue(
    soundId = soundId,
    strikes = strikes,
    vibrate = vibrate,
    earsSealed = earsSealed,
)
