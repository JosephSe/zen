package dev.zen.core.designsystem.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.zen.core.common.ThemeMode
import java.time.LocalTime

private const val THEME_CROSSFADE_MS = 350

object ZenTheme {
    val colors: ZenColors
        @Composable
        @ReadOnlyComposable
        get() = LocalZenColors.current

    val typographyTokens: ZenTypographyTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalZenTypography.current
}

@Composable
fun ZenTheme(
    themeMode: ThemeMode = ThemeMode.CALM_DARK,
    autoNightAmber: Boolean = true,
    localTime: LocalTime = rememberCurrentLocalTime(enabled = autoNightAmber && themeMode != ThemeMode.NIGHT_AMBER),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDarkTheme = isSystemInDarkTheme()
    val effectiveTheme =
        resolveEffectiveTheme(
            themeMode = themeMode,
            autoNightAmber = autoNightAmber,
            systemDarkTheme = systemDarkTheme,
            localTime = localTime,
        )

    val targetColorScheme =
        when (effectiveTheme) {
            EffectiveTheme.CALM_DARK -> CalmDarkColorScheme
            EffectiveTheme.CALM_LIGHT -> CalmLightColorScheme
            EffectiveTheme.NIGHT_AMBER -> NightAmberColorScheme
            EffectiveTheme.DYNAMIC_DARK -> dynamicDarkColorScheme(context)
            EffectiveTheme.DYNAMIC_LIGHT -> dynamicLightColorScheme(context)
        }

    val targetZenColors =
        when (effectiveTheme) {
            EffectiveTheme.CALM_DARK -> CalmDarkZenColors

            EffectiveTheme.CALM_LIGHT -> CalmLightZenColors

            EffectiveTheme.NIGHT_AMBER -> NightAmberZenColors

            EffectiveTheme.DYNAMIC_DARK ->
                CalmDarkZenColors.copy(
                    ringStageProgress = targetColorScheme.primary,
                    ringSequenceProgress = targetColorScheme.secondary,
                    ringBreathingGlow = targetColorScheme.tertiary,
                    stageTimed = targetColorScheme.primary,
                    stageCount = targetColorScheme.secondary,
                    stageOpenHorizon = targetColorScheme.tertiary,
                    cardBorder = targetColorScheme.outlineVariant,
                    recessedWell = targetColorScheme.surfaceContainerLowest,
                    amberAccent = targetColorScheme.primary,
                    indigoAccent = targetColorScheme.secondary,
                )

            EffectiveTheme.DYNAMIC_LIGHT ->
                CalmLightZenColors.copy(
                    ringStageProgress = targetColorScheme.primary,
                    ringSequenceProgress = targetColorScheme.secondary,
                    ringBreathingGlow = targetColorScheme.tertiary,
                    stageTimed = targetColorScheme.primary,
                    stageCount = targetColorScheme.secondary,
                    stageOpenHorizon = targetColorScheme.tertiary,
                    cardBorder = targetColorScheme.outlineVariant,
                    recessedWell = targetColorScheme.surfaceContainerLowest,
                    amberAccent = targetColorScheme.primary,
                    indigoAccent = targetColorScheme.secondary,
                )
        }

    val animatedColorScheme = animateColorScheme(targetColorScheme)
    val animatedZenColors = animateZenColors(targetZenColors)

    CompositionLocalProvider(
        LocalZenColors provides animatedZenColors,
        LocalZenTypography provides ZenTypographyTokens(),
    ) {
        MaterialTheme(
            colorScheme = animatedColorScheme,
            typography = ZenTypography,
            shapes = ZenShapes,
            content = content,
        )
    }
}

@Composable
fun rememberCurrentLocalTime(enabled: Boolean = true): LocalTime {
    val context = LocalContext.current
    var currentTime by remember { mutableStateOf(LocalTime.now()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (enabled) currentTime = LocalTime.now()
    }

    DisposableEffect(context, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    currentTime = LocalTime.now()
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    return currentTime
}

@Composable
private fun animateThemeColor(target: Color): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = THEME_CROSSFADE_MS),
        label = "zenThemeColor",
    )
    return color
}

@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme = target.copy(
    primary = animateThemeColor(target.primary),
    onPrimary = animateThemeColor(target.onPrimary),
    primaryContainer = animateThemeColor(target.primaryContainer),
    onPrimaryContainer = animateThemeColor(target.onPrimaryContainer),
    secondary = animateThemeColor(target.secondary),
    onSecondary = animateThemeColor(target.onSecondary),
    secondaryContainer = animateThemeColor(target.secondaryContainer),
    onSecondaryContainer = animateThemeColor(target.onSecondaryContainer),
    tertiary = animateThemeColor(target.tertiary),
    onTertiary = animateThemeColor(target.onTertiary),
    tertiaryContainer = animateThemeColor(target.tertiaryContainer),
    onTertiaryContainer = animateThemeColor(target.onTertiaryContainer),
    background = animateThemeColor(target.background),
    onBackground = animateThemeColor(target.onBackground),
    surface = animateThemeColor(target.surface),
    onSurface = animateThemeColor(target.onSurface),
    surfaceVariant = animateThemeColor(target.surfaceVariant),
    onSurfaceVariant = animateThemeColor(target.onSurfaceVariant),
    surfaceDim = animateThemeColor(target.surfaceDim),
    surfaceBright = animateThemeColor(target.surfaceBright),
    surfaceContainerLowest = animateThemeColor(target.surfaceContainerLowest),
    surfaceContainerLow = animateThemeColor(target.surfaceContainerLow),
    surfaceContainer = animateThemeColor(target.surfaceContainer),
    surfaceContainerHigh = animateThemeColor(target.surfaceContainerHigh),
    surfaceContainerHighest = animateThemeColor(target.surfaceContainerHighest),
    outline = animateThemeColor(target.outline),
    outlineVariant = animateThemeColor(target.outlineVariant),
    error = animateThemeColor(target.error),
    onError = animateThemeColor(target.onError),
    errorContainer = animateThemeColor(target.errorContainer),
    onErrorContainer = animateThemeColor(target.onErrorContainer),
    inverseSurface = animateThemeColor(target.inverseSurface),
    inverseOnSurface = animateThemeColor(target.inverseOnSurface),
    inversePrimary = animateThemeColor(target.inversePrimary),
    scrim = animateThemeColor(target.scrim),
    surfaceTint = animateThemeColor(target.surfaceTint),
    primaryFixed = animateThemeColor(target.primaryFixed),
    primaryFixedDim = animateThemeColor(target.primaryFixedDim),
    onPrimaryFixed = animateThemeColor(target.onPrimaryFixed),
    onPrimaryFixedVariant = animateThemeColor(target.onPrimaryFixedVariant),
    secondaryFixed = animateThemeColor(target.secondaryFixed),
    secondaryFixedDim = animateThemeColor(target.secondaryFixedDim),
    onSecondaryFixed = animateThemeColor(target.onSecondaryFixed),
    onSecondaryFixedVariant = animateThemeColor(target.onSecondaryFixedVariant),
    tertiaryFixed = animateThemeColor(target.tertiaryFixed),
    tertiaryFixedDim = animateThemeColor(target.tertiaryFixedDim),
    onTertiaryFixed = animateThemeColor(target.onTertiaryFixed),
    onTertiaryFixedVariant = animateThemeColor(target.onTertiaryFixedVariant),
)

@Composable
private fun animateZenColors(target: ZenColors): ZenColors = target.copy(
    veilBackground = animateThemeColor(target.veilBackground),
    veilContent = animateThemeColor(target.veilContent),
    ringTrack = animateThemeColor(target.ringTrack),
    ringStageProgress = animateThemeColor(target.ringStageProgress),
    ringSequenceProgress = animateThemeColor(target.ringSequenceProgress),
    ringBreathingGlow = animateThemeColor(target.ringBreathingGlow),
    stageTimed = animateThemeColor(target.stageTimed),
    stageCount = animateThemeColor(target.stageCount),
    stageOpenHorizon = animateThemeColor(target.stageOpenHorizon),
    amberWarning = animateThemeColor(target.amberWarning),
    cardBorder = animateThemeColor(target.cardBorder),
    recessedWell = animateThemeColor(target.recessedWell),
    amberAccent = animateThemeColor(target.amberAccent),
    indigoAccent = animateThemeColor(target.indigoAccent),
    hypnoAwake = animateThemeColor(target.hypnoAwake),
    hypnoRem = animateThemeColor(target.hypnoRem),
    hypnoLight = animateThemeColor(target.hypnoLight),
    hypnoDeep = animateThemeColor(target.hypnoDeep),
)
