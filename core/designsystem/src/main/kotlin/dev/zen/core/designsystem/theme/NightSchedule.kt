package dev.zen.core.designsystem.theme

import dev.zen.core.common.ThemeMode
import java.time.LocalTime

enum class EffectiveTheme {
    CALM_DARK,
    CALM_LIGHT,
    NIGHT_AMBER,
    DYNAMIC_DARK,
    DYNAMIC_LIGHT,
}

fun isNightAmberWindow(localTime: LocalTime = LocalTime.now()): Boolean = localTime.hour >= 21 || localTime.hour < 7

fun resolveEffectiveTheme(
    themeMode: ThemeMode,
    autoNightAmber: Boolean,
    systemDarkTheme: Boolean,
    localTime: LocalTime = LocalTime.now(),
): EffectiveTheme {
    if (themeMode == ThemeMode.NIGHT_AMBER) {
        return EffectiveTheme.NIGHT_AMBER
    }
    if (autoNightAmber && isNightAmberWindow(localTime)) {
        return EffectiveTheme.NIGHT_AMBER
    }
    return when (themeMode) {
        ThemeMode.CALM_DARK -> EffectiveTheme.CALM_DARK
        ThemeMode.NIGHT_AMBER -> EffectiveTheme.NIGHT_AMBER
        ThemeMode.SYSTEM -> if (systemDarkTheme) EffectiveTheme.CALM_DARK else EffectiveTheme.CALM_LIGHT
        ThemeMode.DYNAMIC -> if (systemDarkTheme) EffectiveTheme.DYNAMIC_DARK else EffectiveTheme.DYNAMIC_LIGHT
    }
}
