package dev.zen.core.datastore

import dev.zen.core.audio.BellPlaybackSettings

/** Daytime bell playback for these settings (perceptual volume, chosen stream, global vibrate). */
fun ZenSettings.toBellPlayback(): BellPlaybackSettings = BellPlaybackSettings(
    volumePct = bellVolumePct,
    output = audioOutput,
    vibrateWithBell = vibrateWithBell,
)
