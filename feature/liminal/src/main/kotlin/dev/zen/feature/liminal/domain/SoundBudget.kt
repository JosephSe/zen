package dev.zen.feature.liminal.domain

/**
 * Maximum scheduled sounds for one night. Sanctum, Night Setup and the armed runtime all
 * count the cues [LiminalTimeline.start] would actually place before cutoff.
 * A scheduled sound is not a sound the sleeper heard.
 */
object SoundBudget {
    fun maximum(config: LiminalConfig, nowElapsed: Long = 0L, nowWall: Long = 0L): Int {
        if (config.contract.captureOnly || config.wristCue != WristCueMode.OFF) return 0
        val runtime = LiminalTimeline.start(config, nowElapsed, nowWall)
        val cutoff = runtime.outputs.cutoffElapsed
        return runtime.pendingCues.count { cue ->
            cue.kind != CueKind.NOD && cue.atElapsed < cutoff
        }
    }

    fun sentence(count: Int): String = when (count) {
        0 -> "No scheduled sounds"
        1 -> "Up to 1 sound"
        else -> "Up to $count sounds"
    }
}
