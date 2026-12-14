package dev.zen.core.designsystem.theme

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.LightPolicy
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

    @Test
    fun resolveLightPolicy_durableLatchHoldsNightSafePast0700AndOverridesDynamicDayThemes() {
        val morningAfter0700 = LocalTime.of(8, 30)

        // Latched Night-safe holds even after 07:00 when the user's saved theme is Dynamic or Light.
        assertThat(
            resolveLightPolicy(
                explicitPolicy = null,
                nightSafeLatched = true,
                themeMode = ThemeMode.DYNAMIC,
                autoNightAmber = true,
                localTime = morningAfter0700,
            ),
        ).isEqualTo(LightPolicy.NIGHT_SAFE)

        assertThat(
            resolveEffectiveTheme(
                themeMode = ThemeMode.DYNAMIC,
                autoNightAmber = true,
                systemDarkTheme = false,
                localTime = morningAfter0700,
                nightSafeLatched = true,
            ),
        ).isEqualTo(EffectiveTheme.NIGHT_AMBER)

        // Once released ("Use daytime light"), daytime preference resumes.
        assertThat(
            resolveLightPolicy(
                explicitPolicy = null,
                nightSafeLatched = false,
                themeMode = ThemeMode.DYNAMIC,
                autoNightAmber = true,
                localTime = morningAfter0700,
            ),
        ).isEqualTo(LightPolicy.DAY)

        // Explicit BLACK route policy outranks everything.
        assertThat(
            resolveLightPolicy(
                explicitPolicy = LightPolicy.BLACK,
                nightSafeLatched = false,
                themeMode = ThemeMode.SYSTEM,
                autoNightAmber = false,
                localTime = morningAfter0700,
            ),
        ).isEqualTo(LightPolicy.BLACK)
    }

    @Test
    fun releasedDaytimeSettings_insideTheWindowTurnsAutoOffAndKeepsADayTheme() {
        val (theme, auto) =
            releasedDaytimeSettings(
                theme = ThemeMode.DYNAMIC,
                autoNightAmber = true,
                now = LocalTime.of(22, 30),
            )
        assertThat(theme).isEqualTo(ThemeMode.DYNAMIC)
        assertThat(auto).isFalse()
    }

    @Test
    fun releasedDaytimeSettings_afterTheWindowRestoresThePreviousTheme() {
        val (theme, auto) =
            releasedDaytimeSettings(
                theme = ThemeMode.NIGHT_AMBER,
                autoNightAmber = true,
                now = LocalTime.of(8, 30),
                restoredTheme = ThemeMode.SYSTEM,
            )
        assertThat(theme).isEqualTo(ThemeMode.SYSTEM)
        assertThat(auto).isTrue()
    }
}
