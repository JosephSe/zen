package dev.zen.core.testing

import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.common.PhenomenonTag

/** Records haptic cues by name: `bead`, `milestone`, `hold`, `pulse`, `swell`, `wave_up`, `wave_down`, `cancel`. */
class FakeHapticCuePlayer : HapticCuePlayer {
    val calls = mutableListOf<String>()
    override fun receipt() {
        calls += "receipt"
    }

    override fun apertureOpen() {
        calls += "open"
    }

    override fun apertureSeal() {
        calls += "seal"
    }

    override fun detent() {
        calls += "detent"
    }

    override fun glyph(tag: PhenomenonTag) {
        calls += tag.name
    }

    override fun beadTick() {
        calls += "bead"
    }

    override fun milestoneTick() {
        calls += "milestone"
    }

    override fun holdRamp() {
        calls += "hold"
    }

    override fun bellPulse() {
        calls += "pulse"
    }

    override fun jyotiSwell() {
        calls += "swell"
    }

    override fun breathWave(durationMs: Long, rising: Boolean) {
        calls += if (rising) "wave_up" else "wave_down"
    }

    override fun cancel() {
        calls += "cancel"
    }
}
