package dev.zen.core.common

import android.media.AudioManager

enum class AudioOutput {
    ALARM,
    MEDIA,
}

/** The `AudioManager.STREAM_*` an output plays on. */
fun AudioOutput.streamType(): Int = when (this) {
    AudioOutput.ALARM -> AudioManager.STREAM_ALARM
    AudioOutput.MEDIA -> AudioManager.STREAM_MUSIC
}
