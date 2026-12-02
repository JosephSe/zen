package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

// #62: a wave starting with a bell waits this long before its own haptics, so it never replaces the bell's.
class BellHapticSpanTest {
    private val settings = BellPlaybackSettings()

    @Test
    fun anEarsSealedBell_holdsTheVibratorForItsWholeSwell() {
        assertThat(BellCue("bowl_soft", earsSealed = true).hapticSpanMs(settings)).isEqualTo(2_000L)
    }

    @Test
    fun aPlainBell_holdsItForTheInCallPulseThatStandsInForIt() {
        assertThat(BellCue("bowl_soft").hapticSpanMs(settings)).isEqualTo(250L)
    }

    @Test
    fun aVibratingBell_holdsItUntilItsLastStrikesPulse() {
        assertThat(BellCue("bowl_soft", strikes = 3, vibrate = true).hapticSpanMs(settings)).isEqualTo(5_250L)
        assertThat(BellCue("bowl_soft", strikes = 2).hapticSpanMs(settings.copy(vibrateWithBell = true))).isEqualTo(2_750L)
    }

    @Test
    fun anEarsSealedVibratingBell_holdsItForTheLongerOfTheSwellAndThePulses() {
        assertThat(BellCue("bowl_soft", strikes = 1, vibrate = true, earsSealed = true).hapticSpanMs(settings)).isEqualTo(2_000L)
        assertThat(BellCue("bowl_soft", strikes = 3, vibrate = true, earsSealed = true).hapticSpanMs(settings)).isEqualTo(5_250L)
    }
}
