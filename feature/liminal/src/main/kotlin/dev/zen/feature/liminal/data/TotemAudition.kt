package dev.zen.feature.liminal.data

import dev.zen.core.audio.BellCatalog
import dev.zen.core.audio.BellCue
import dev.zen.core.audio.BellPlaybackSettings
import dev.zen.core.audio.BellPlayer
import dev.zen.core.common.AudioOutput
import dev.zen.feature.liminal.domain.NightOutputPolicy
import kotlinx.coroutines.Job
import javax.inject.Inject

/**
 * Plays one totem at an absolute dB level. Volume stays at 100 % so the level is exactly
 * `10^(dB / 20)` of full scale on the chosen stream; the totem's own swell is the fade-in.
 */
class TotemAudition
@Inject
constructor(
    private val bellPlayer: BellPlayer,
) {
    fun play(totemSoundId: String, output: AudioOutput, levelDb: Float, nightStartElapsed: Long? = null): Job = bellPlayer.launch(
        BellCue(soundId = BellCatalog.resolveTotem(totemSoundId).id),
        BellPlaybackSettings(
            volumePct = 100f,
            output = output,
            attenuationDb = levelDb,
            nightDeadlineElapsed = nightStartElapsed?.plus(NightOutputPolicy.GHOST_MS),
        ),
    )

    fun stop() {
        bellPlayer.stop()
    }
}
