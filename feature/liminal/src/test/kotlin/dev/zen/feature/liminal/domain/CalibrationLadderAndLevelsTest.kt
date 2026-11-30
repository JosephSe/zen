package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class CalibrationLadderAndLevelsTest {
    @Test
    fun ladder_risesInThreeDbStepsFromMinus54ToMinus6() {
        assertThat(CalibrationLadder.stepsDb)
            .containsExactly(-54f, -51f, -48f, -45f, -42f, -39f, -36f, -33f, -30f, -27f, -24f, -21f, -18f, -15f, -12f, -9f, -6f)
            .inOrder()
        assertThat(CalibrationLadder.LEAD_IN).isEqualTo(3.seconds)
        assertThat(CalibrationLadder.PULSE_INTERVAL).isEqualTo(2_800.milliseconds)
    }

    @Test
    fun ladder_startsSoftlyAtAboutPointTwoPercent() {
        assertThat(AcousticLevels.percentOf(-54f).toDouble()).isWithin(0.005).of(0.1995)
        assertThat(AcousticLevels.percentOf(-6f).toDouble()).isWithin(0.05).of(50.12)
        assertThat(AcousticLevels.formatPercent(-54f, Locale.US)).isEqualTo("0.2 %")
        assertThat(AcousticLevels.formatPercent(-36f, Locale.US)).isEqualTo("1.6 %")
        assertThat(AcousticLevels.formatPercent(-6f, Locale.US)).isEqualTo("50 %")
    }

    @Test
    fun capturedLevel_creditsAnEarlyTapToThePreviousPulse() {
        assertThat(CalibrationLadder.capturedLevelDb(stepIndex = 4, withinReactionGrace = false)).isEqualTo(-42f)
        assertThat(CalibrationLadder.capturedLevelDb(stepIndex = 4, withinReactionGrace = true)).isEqualTo(-45f)
        // The first pulse has nothing before it.
        assertThat(CalibrationLadder.capturedLevelDb(stepIndex = 0, withinReactionGrace = true)).isEqualTo(-54f)
    }

    @Test
    fun levels_clampAndCombine() {
        assertThat(AcousticLevels.clampFloor(-80f)).isEqualTo(-54f)
        assertThat(AcousticLevels.clampFloor(0f)).isEqualTo(-6f)
        assertThat(AcousticLevels.clampBoost(9f)).isEqualTo(6f)
        assertThat(AcousticLevels.clampBoost(-3f)).isEqualTo(-1f)
        assertThat(AcousticLevels.clampBoost(2.3f)).isEqualTo(2.5f)
        assertThat(AcousticLevels.cueLevelDb(-36f, 2f)).isEqualTo(-34f)
        assertThat(AcousticLevels.cueLevelDb(-6f, 6f)).isEqualTo(0f)
        assertThat(AcousticProfile(id = 1L, name = "p", whisperFloorDb = -42f, cueBoostDb = 1.5f).cueLevelDb).isEqualTo(-40.5f)
    }

    @Test
    fun formatDb_usesTrueMinusAndOptionalPlus() {
        assertThat(AcousticLevels.formatDb(-36f, Locale.US)).isEqualTo("−36 dB")
        assertThat(AcousticLevels.formatDb(-40.5f, Locale.US)).isEqualTo("−40.5 dB")
        assertThat(AcousticLevels.formatDb(2f, Locale.US, signed = true)).isEqualTo("+2 dB")
        assertThat(AcousticLevels.formatDb(0f, Locale.US, signed = true)).isEqualTo("0 dB")
    }
}
