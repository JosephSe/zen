package dev.zen.feature.liminal.testing

import dev.zen.feature.liminal.data.VoiceMemoRecorder
import java.io.File

/** Writes a stand-in file on start; [durationMs] `null` simulates a hold too short to keep. */
class FakeVoiceMemoRecorder : VoiceMemoRecorder {
    var available = true
    var durationMs: Long? = 4_000L
    var recording: File? = null
    val started = mutableListOf<File>()
    var stops = 0

    /** Runs as the microphone is being opened. */
    var onStart: () -> Unit = {}

    override suspend fun start(file: File): Boolean {
        onStart()
        if (!available || recording != null) return false
        file.writeText("aac")
        recording = file
        started += file
        return true
    }

    override suspend fun stop(): Long? {
        stops++
        recording ?: return null
        recording = null
        return durationMs
    }
}
