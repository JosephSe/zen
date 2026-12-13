package dev.zen.core.designsystem.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.zen.core.common.LightPolicy
import dev.zen.core.common.NightWindowSchedule
import dev.zen.core.common.ThemeMode
import java.time.LocalTime

/** Plan 0004 §3.1: Day ↔ Night switch is 120 ms fade to black, token swap while black, 180 ms reveal. */
const val DAY_TO_NIGHT_FADE_TO_BLACK_MS = 120
const val DAY_TO_NIGHT_REVEAL_MS = 180

val LocalLightPolicy = staticCompositionLocalOf { LightPolicy.DAY }

object ZenTheme {
    val colors: ZenColors
        @Composable
        @ReadOnlyComposable
        get() = LocalZenColors.current

    val typographyTokens: ZenTypographyTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalZenTypography.current

    val spacing: ZenSpacingTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalZenSpacing.current

    val lightPolicy: LightPolicy
        @Composable
        @ReadOnlyComposable
        get() = LocalLightPolicy.current
}

@Immutable
private data class ThemeSnapshot(
    val lightPolicy: LightPolicy,
    val effectiveTheme: EffectiveTheme,
    val colorScheme: ColorScheme,
    val zenColors: ZenColors,
)

private val NightSafeSelectionColors =
    TextSelectionColors(
        handleColor = NightSafePrimaryText,
        backgroundColor = NightSafePrimaryText.copy(alpha = 0.28f),
    )

private val BlackSelectionColors =
    TextSelectionColors(
        handleColor = Color.Black,
        backgroundColor = Color.Black,
    )

@OptIn(ExperimentalMaterial3Api::class)
private val NightSafeRippleConfiguration =
    RippleConfiguration(color = NightSafeAccent)

/** Per-pixel spectral ceiling for closed Night-safe composition: min(R, 0xFF), min(G, 0x5A), min(B, 0x00). */
private val NightSafeSpectralCeiling = Color(0xFFFF5A00)

@Composable
fun isReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    if (context.resources == null) return false
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }.getOrDefault(false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZenTheme(
    themeMode: ThemeMode = ThemeMode.CALM_DARK,
    autoNightAmber: Boolean = true,
    localTime: LocalTime =
        rememberCurrentLocalTime(
            enabled = autoNightAmber && themeMode != ThemeMode.NIGHT_AMBER,
        ),
    nightSafeLatched: Boolean = false,
    lightPolicy: LightPolicy? = null,
    nightWindowSchedule: NightWindowSchedule = NightWindowSchedule(),
    reducedMotion: Boolean = isReducedMotionEnabled(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDarkTheme = isSystemInDarkTheme()
    val resolvedPolicy =
        resolveLightPolicy(
            explicitPolicy = lightPolicy,
            nightSafeLatched = nightSafeLatched,
            themeMode = themeMode,
            autoNightAmber = autoNightAmber,
            localTime = localTime,
            schedule = nightWindowSchedule,
        )
    val effectiveTheme =
        resolveEffectiveTheme(
            themeMode = themeMode,
            autoNightAmber = autoNightAmber,
            systemDarkTheme = systemDarkTheme,
            localTime = localTime,
            nightSafeLatched = nightSafeLatched,
            lightPolicy = resolvedPolicy,
            schedule = nightWindowSchedule,
        )

    val targetColorScheme =
        when (resolvedPolicy) {
            LightPolicy.BLACK -> BlackColorScheme

            LightPolicy.NIGHT_SAFE -> NightAmberColorScheme

            LightPolicy.DAY ->
                when (effectiveTheme) {
                    EffectiveTheme.CALM_DARK -> CalmDarkColorScheme
                    EffectiveTheme.CALM_LIGHT -> CalmLightColorScheme
                    EffectiveTheme.NIGHT_AMBER -> NightAmberColorScheme
                    EffectiveTheme.DYNAMIC_DARK -> dynamicDarkColorScheme(context)
                    EffectiveTheme.DYNAMIC_LIGHT -> dynamicLightColorScheme(context)
                }
        }

    val targetZenColors =
        when (resolvedPolicy) {
            LightPolicy.BLACK -> BlackZenColors

            LightPolicy.NIGHT_SAFE -> NightAmberZenColors

            LightPolicy.DAY ->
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
                            hairline = targetColorScheme.outlineVariant,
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
                            hairline = targetColorScheme.outlineVariant,
                            recessedWell = targetColorScheme.surfaceContainerLowest,
                            amberAccent = targetColorScheme.primary,
                            indigoAccent = targetColorScheme.secondary,
                        )
                }
        }

    val targetSnapshot =
        ThemeSnapshot(
            lightPolicy = resolvedPolicy,
            effectiveTheme = effectiveTheme,
            colorScheme = targetColorScheme,
            zenColors = targetZenColors,
        )

    var displayedSnapshot by remember { mutableStateOf(targetSnapshot) }
    val transitionBlackAlpha = remember { Animatable(0f) }

    val sameLightPolicy = displayedSnapshot.lightPolicy == targetSnapshot.lightPolicy
    if (reducedMotion || sameLightPolicy) {
        displayedSnapshot = targetSnapshot
    }

    LaunchedEffect(targetSnapshot, reducedMotion) {
        if (reducedMotion || displayedSnapshot.lightPolicy == targetSnapshot.lightPolicy) {
            displayedSnapshot = targetSnapshot
            if (transitionBlackAlpha.value != 0f) {
                transitionBlackAlpha.snapTo(0f)
            }
            return@LaunchedEffect
        }
        when {
            targetSnapshot.lightPolicy == LightPolicy.BLACK -> {
                transitionBlackAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = DAY_TO_NIGHT_FADE_TO_BLACK_MS, easing = LinearEasing),
                )
                displayedSnapshot = targetSnapshot
                transitionBlackAlpha.snapTo(0f)
            }

            displayedSnapshot.lightPolicy == LightPolicy.BLACK -> {
                transitionBlackAlpha.snapTo(1f)
                displayedSnapshot = targetSnapshot
                transitionBlackAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = DAY_TO_NIGHT_REVEAL_MS, easing = LinearEasing),
                )
            }

            else -> {
                // Day ↔ Night-safe: 120 ms fade to #000000, atomic token swap while black, 180 ms reveal.
                transitionBlackAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = DAY_TO_NIGHT_FADE_TO_BLACK_MS, easing = LinearEasing),
                )
                displayedSnapshot = targetSnapshot
                transitionBlackAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = DAY_TO_NIGHT_REVEAL_MS, easing = LinearEasing),
                )
            }
        }
    }

    val activePolicy = displayedSnapshot.lightPolicy
    val veilAlpha = if (reducedMotion) 0f else transitionBlackAlpha.value
    val clampNightSafeLayer = activePolicy == LightPolicy.NIGHT_SAFE && (veilAlpha > 0f || reducedMotion)

    val providedValues =
        buildList<ProvidedValue<*>> {
            add(LocalLightPolicy provides activePolicy)
            add(LocalZenColors provides displayedSnapshot.zenColors)
            add(LocalZenTypography provides ZenTypographyTokens.forLightPolicy(activePolicy))
            add(LocalZenSpacing provides ZenSpacingTokens.forLightPolicy(activePolicy))
            when (activePolicy) {
                LightPolicy.DAY -> Unit

                LightPolicy.NIGHT_SAFE -> {
                    add(LocalRippleConfiguration provides NightSafeRippleConfiguration)
                    add(LocalTextSelectionColors provides NightSafeSelectionColors)
                    add(LocalOverscrollFactory provides null)
                }

                LightPolicy.BLACK -> {
                    add(LocalRippleConfiguration provides null)
                    add(LocalTextSelectionColors provides BlackSelectionColors)
                    add(LocalOverscrollFactory provides null)
                }
            }
        }.toTypedArray()

    CompositionLocalProvider(*providedValues) {
        MaterialTheme(
            colorScheme = displayedSnapshot.colorScheme,
            typography = ZenTypography,
            shapes = ZenShapes,
        ) {
            Box(
                modifier =
                Modifier
                    .fillMaxSize()
                    .then(if (activePolicy == LightPolicy.BLACK) Modifier.background(Color.Black) else Modifier)
                    .drawWithContent {
                        if (activePolicy == LightPolicy.BLACK) {
                            drawRect(Color.Black)
                        } else if (clampNightSafeLayer) {
                            drawIntoCanvas { canvas ->
                                canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint())
                                drawContent()
                                drawRect(color = NightSafeSpectralCeiling, blendMode = BlendMode.Darken)
                                canvas.restore()
                            }
                        } else {
                            drawContent()
                        }
                        if (activePolicy != LightPolicy.BLACK && veilAlpha > 0f) {
                            drawRect(Color.Black.copy(alpha = veilAlpha.coerceIn(0f, 1f)))
                        }
                    },
            ) {
                content()
            }
        }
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
