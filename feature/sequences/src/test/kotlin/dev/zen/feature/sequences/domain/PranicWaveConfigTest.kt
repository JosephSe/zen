package dev.zen.feature.sequences.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.PranicWaveTiming
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class PranicWaveConfigTest {
    @Test
    fun defaults_matchThePlan() {
        val config = PranicWaveConfig()
        assertThat(config.inhaleMs).isEqualTo(10_000L)
        assertThat(config.crownHoldMs).isEqualTo(2_000L)
        assertThat(config.exhaleMs).isEqualTo(10_000L)
        assertThat(config.rootHoldMs).isEqualTo(1_000L)
        assertThat(config.lengtheningPctPerSixCycles).isEqualTo(2f)
        assertThat(config.maxScaleFactor).isEqualTo(1.30f)
        assertThat(config.modality).isEqualTo(WaveModality.HARMONIC_AUDIO)
        assertThat(config.isValid).isTrue()
    }

    @Test
    fun validation_coversEveryRange() {
        assertThat(PranicWaveConfig(inhaleMs = 1_999L).isValid).isFalse()
        assertThat(PranicWaveConfig(inhaleMs = 30_001L).isValid).isFalse()
        assertThat(PranicWaveConfig(exhaleMs = 1_000L).isValid).isFalse()
        assertThat(PranicWaveConfig(crownHoldMs = -1L).isValid).isFalse()
        assertThat(PranicWaveConfig(rootHoldMs = 15_001L).isValid).isFalse()
        assertThat(PranicWaveConfig(lengtheningPctPerSixCycles = 5.1f).isValid).isFalse()
        assertThat(PranicWaveConfig(lengtheningPctPerSixCycles = -0.1f).isValid).isFalse()
        assertThat(PranicWaveConfig(maxScaleFactor = 1.31f).isValid).isFalse()
        assertThat(PranicWaveConfig(maxScaleFactor = 0.9f).isValid).isFalse()
        assertThat(
            PranicWaveConfig(
                inhaleMs = 2_000L,
                crownHoldMs = 0L,
                exhaleMs = 30_000L,
                rootHoldMs = 15_000L,
                lengtheningPctPerSixCycles = 0f,
                maxScaleFactor = 1f,
            ).isValid,
        ).isTrue()
    }

    @Test
    fun sanitized_clampsIntoRange() {
        val wild =
            PranicWaveConfig(
                inhaleMs = 500L,
                crownHoldMs = 20_000L,
                exhaleMs = 90_000L,
                rootHoldMs = -5L,
                lengtheningPctPerSixCycles = 9f,
                maxScaleFactor = 2f,
            ).sanitized()
        assertThat(wild).isEqualTo(
            PranicWaveConfig(
                inhaleMs = 2_000L,
                crownHoldMs = 15_000L,
                exhaleMs = 30_000L,
                rootHoldMs = 0L,
                lengtheningPctPerSixCycles = 5f,
                maxScaleFactor = 1.30f,
            ),
        )
        assertThat(wild.isValid).isTrue()
    }

    @Test
    fun timingAndCue_carryTheConfigAndModality() {
        val config = PranicWaveConfig(inhaleMs = 6_000L, modality = WaveModality.BOTH)
        assertThat(config.toTiming()).isEqualTo(PranicWaveTiming(6_000L, 2_000L, 10_000L, 1_000L, 2f, 1.30f))
        assertThat(config.toCue().tone).isTrue()
        assertThat(config.toCue().haptics).isTrue()
        assertThat(PranicWaveConfig(modality = WaveModality.HAPTIC).toCue().tone).isFalse()
        assertThat(PranicWaveConfig(modality = WaveModality.HARMONIC_AUDIO).toCue().haptics).isFalse()
    }

    @Test
    fun stageSpecs_exposeTheirWaveOnlyForTimedAndCount() {
        val wave = PranicWaveConfig()
        assertThat(StageSpec.Timed(5.minutes, wave = wave).waveConfig).isEqualTo(wave)
        assertThat(StageSpec.Count(24, wave = wave).waveConfig).isEqualTo(wave)
        assertThat(StageSpec.OpenHorizon(5.minutes).waveConfig).isNull()
        assertThat(StageSpec.Count(24, wave = wave, autoCountFromWave = true).countsFromWave).isTrue()
        assertThat(StageSpec.Count(24, wave = null, autoCountFromWave = true).countsFromWave).isFalse()
    }

    @Test
    fun sanitizedStage_dropsAutoCountWithoutAWave_andClampsTheWave() {
        assertThat(StageSpec.Count(24, wave = null, autoCountFromWave = true).sanitized())
            .isEqualTo(StageSpec.Count(24, wave = null, autoCountFromWave = false))
        assertThat((StageSpec.Timed(5.minutes, wave = PranicWaveConfig(inhaleMs = 1L)).sanitized() as StageSpec.Timed).wave?.inhaleMs)
            .isEqualTo(2_000L)
    }

    @Test
    fun convertTo_carriesTheWaveBetweenTimedAndCount_butNotAutoCount() {
        val wave = PranicWaveConfig(inhaleMs = 7_000L)
        val count = StageSpec.Count(24, wave = wave, autoCountFromWave = true)
        val timed = count.convertTo(StageKind.TIMED) as StageSpec.Timed
        assertThat(timed.wave).isEqualTo(wave)
        val backToCount = timed.convertTo(StageKind.COUNT) as StageSpec.Count
        assertThat(backToCount.wave).isEqualTo(wave)
        assertThat(backToCount.autoCountFromWave).isFalse()
        assertThat(timed.convertTo(StageKind.OPEN_HORIZON).waveConfig).isNull()
    }
}
