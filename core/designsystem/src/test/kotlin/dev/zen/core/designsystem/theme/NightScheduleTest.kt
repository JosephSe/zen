package dev.zen.core.designsystem.theme

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.ThemeMode
import org.junit.Test
import java.time.LocalTime

class NightScheduleTest {
    @Test
    fun isNightAmberWindow_matches2100To0700Boundary() {
        assertThat(isNightAmberWindow(LocalTime.of(20, 59))).isFalse()
        assertThat(isNightAmberWindow(LocalTime.of(21, 0))).isTrue()
        assertThat(isNightAmberWindow(LocalTime.of(23, 59))).isTrue()
        assertThat(isNightAmberWindow(LocalTime.of(0, 0))).isTrue()
        assertThat(isNightAmberWindow(LocalTime.of(2, 30))).isTrue()
        assertThat(isNightAmberWindow(LocalTime.of(6, 59))).isTrue()
        assertThat(isNightAmberWindow(LocalTime.of(7, 0))).isFalse()
        assertThat(isNightAmberWindow(LocalTime.of(14, 15))).isFalse()
    }

    @Test
    fun resolveEffectiveTheme_respectsAutoNightAmberAndExplicitNightAmber() {
        val nightTime = LocalTime.of(22, 0)
        val dayTime = LocalTime.of(12, 0)

        assertThat(
            resolveEffectiveTheme(
                themeMode = ThemeMode.CALM_DARK,
                autoNightAmber = true,
                systemDarkTheme = true,
                localTime = nightTime,
            ),
        ).isEqualTo(EffectiveTheme.NIGHT_AMBER)

        assertThat(
            resolveEffectiveTheme(
                themeMode = ThemeMode.CALM_DARK,
                autoNightAmber = false,
                systemDarkTheme = true,
                localTime = nightTime,
            ),
        ).isEqualTo(EffectiveTheme.CALM_DARK)

        assertThat(
            resolveEffectiveTheme(
                themeMode = ThemeMode.NIGHT_AMBER,
                autoNightAmber = false,
                systemDarkTheme = false,
                localTime = dayTime,
            ),
        ).isEqualTo(EffectiveTheme.NIGHT_AMBER)

        assertThat(
            resolveEffectiveTheme(
                themeMode = ThemeMode.SYSTEM,
                autoNightAmber = true,
                systemDarkTheme = false,
                localTime = dayTime,
            ),
        ).isEqualTo(EffectiveTheme.CALM_LIGHT)
    }
}
