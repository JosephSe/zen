package dev.zen.core.designsystem.theme

import dev.zen.core.common.LightPolicy
import dev.zen.core.common.NightWindowSchedule
import dev.zen.core.common.ThemeMode
import java.time.LocalTime

enum class EffectiveTheme {
    CALM_DARK,
    CALM_LIGHT,
    NIGHT_AMBER,
    DYNAMIC_DARK,
    DYNAMIC_LIGHT,
}

fun isNightAmberWindow(
    localTime: LocalTime = LocalTime.now(),
    schedule: NightWindowSchedule = NightWindowSchedule(),
): Boolean = schedule.contains(localTime)

/**
 * Resolves the active [LightPolicy] (plan 0004 §2.2, U1.2):
 * 1. An explicit route/veil policy ([LightPolicy.BLACK] or [LightPolicy.NIGHT_SAFE] or [LightPolicy.DAY]) wins.
 * 2. Otherwise, a durable [nightSafeLatched] holds [LightPolicy.NIGHT_SAFE] across clock boundaries (e.g. 07:00),
 *    process restarts, and night completion until the owner explicitly selects "Use daytime light".
 * 3. Otherwise, [ThemeMode.NIGHT_AMBER] or [autoNightAmber] inside [schedule] (default `21:00–07:00`) enters [LightPolicy.NIGHT_SAFE].
 * 4. Otherwise, [LightPolicy.DAY] preserves the owner's daytime/dark theme preference.
 */
fun resolveLightPolicy(
    explicitPolicy: LightPolicy? = null,
    nightSafeLatched: Boolean = false,
    themeMode: ThemeMode = ThemeMode.CALM_DARK,
    autoNightAmber: Boolean = true,
    localTime: LocalTime = LocalTime.now(),
    schedule: NightWindowSchedule = NightWindowSchedule(),
): LightPolicy {
    if (explicitPolicy != null) return explicitPolicy
    if (nightSafeLatched) return LightPolicy.NIGHT_SAFE
    if (themeMode == ThemeMode.NIGHT_AMBER) return LightPolicy.NIGHT_SAFE
    if (autoNightAmber && isNightAmberWindow(localTime, schedule)) return LightPolicy.NIGHT_SAFE
    return LightPolicy.DAY
}

/**
 * Settings after "Use daytime light" (plan 0004 §2.2).
 *
 * The caller clears the latch. Inside the night window, auto night amber turns off so the clock
 * does not put Night Amber straight back. An explicit Night Amber theme returns to [restoredTheme].
 */
fun releasedDaytimeSettings(
    theme: ThemeMode,
    autoNightAmber: Boolean,
    schedule: NightWindowSchedule = NightWindowSchedule(),
    now: LocalTime = LocalTime.now(),
    restoredTheme: ThemeMode = ThemeMode.CALM_DARK,
): Pair<ThemeMode, Boolean> {
    val nextAuto = if (autoNightAmber && isNightAmberWindow(now, schedule)) false else autoNightAmber
    val restored = if (theme == ThemeMode.NIGHT_AMBER) restoredTheme else theme
    val nextTheme = if (restored == ThemeMode.NIGHT_AMBER) ThemeMode.CALM_DARK else restored
    return nextTheme to nextAuto
}

fun resolveEffectiveTheme(
    themeMode: ThemeMode,
    autoNightAmber: Boolean,
    systemDarkTheme: Boolean,
    localTime: LocalTime = LocalTime.now(),
    nightSafeLatched: Boolean = false,
    lightPolicy: LightPolicy? = null,
    schedule: NightWindowSchedule = NightWindowSchedule(),
): EffectiveTheme {
    val resolvedPolicy =
        resolveLightPolicy(
            explicitPolicy = lightPolicy,
            nightSafeLatched = nightSafeLatched,
            themeMode = themeMode,
            autoNightAmber = autoNightAmber,
            localTime = localTime,
            schedule = schedule,
        )
    if (resolvedPolicy != LightPolicy.DAY) {
        return EffectiveTheme.NIGHT_AMBER
    }
    return when (themeMode) {
        ThemeMode.CALM_DARK -> EffectiveTheme.CALM_DARK
        ThemeMode.PAPER -> EffectiveTheme.CALM_LIGHT
        ThemeMode.NIGHT_AMBER -> EffectiveTheme.NIGHT_AMBER
        ThemeMode.SYSTEM -> if (systemDarkTheme) EffectiveTheme.CALM_DARK else EffectiveTheme.CALM_LIGHT
        ThemeMode.DYNAMIC -> if (systemDarkTheme) EffectiveTheme.DYNAMIC_DARK else EffectiveTheme.DYNAMIC_LIGHT
    }
}
