package dev.zen.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Closed Night-safe tokens (plan 0004 §3.1, U1.2): B == 0, G <= 0x5A across every token. */
val NightSafeBackground = Color(0xFF000000)
val NightSafePrimaryText = Color(0xFFE05A00)
val NightSafeAccent = Color(0xFFC85A00)
val NightSafeHairline = Color(0xFF6E3200)
val NightSafeError = Color(0xFFF04600)

/**
 * Zen Sadhana Instrument — Obsidian + Solar Amber (590 nm) + Celestial Indigo palette.
 */
val CalmDarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFFFB87B),
        onPrimary = Color(0xFF3E1E00),
        primaryContainer = Color(0xFFFF8F00),
        onPrimaryContainer = Color(0xFF2B1400),
        secondary = Color(0xFFBAC3FF),
        onSecondary = Color(0xFF15267B),
        secondaryContainer = Color(0xFF2F3F92),
        onSecondaryContainer = Color(0xFFDEE0FF),
        tertiary = Color(0xFFFFBB3B),
        onTertiary = Color(0xFF432C00),
        tertiaryContainer = Color(0xFFE39F00),
        onTertiaryContainer = Color(0xFF281900),
        background = Color(0xFF121315),
        onBackground = Color(0xFFE3E2E4),
        surface = Color(0xFF121315),
        onSurface = Color(0xFFE3E2E4),
        surfaceVariant = Color(0xFF292A2C),
        onSurfaceVariant = Color(0xFFDCC1AE),
        surfaceDim = Color(0xFF121315),
        surfaceBright = Color(0xFF38393B),
        surfaceContainerLowest = Color(0xFF0D0E10),
        surfaceContainerLow = Color(0xFF1B1C1E),
        surfaceContainer = Color(0xFF1F2022),
        surfaceContainerHigh = Color(0xFF292A2C),
        surfaceContainerHighest = Color(0xFF343537),
        outline = Color(0xFFA48C7A),
        outlineVariant = Color(0xFF564334),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        inverseSurface = Color(0xFFE3E2E4),
        inverseOnSurface = Color(0xFF303032),
        inversePrimary = Color(0xFF8F4E00),
        scrim = Color(0xFF000000),
        surfaceTint = Color(0xFFFFB77A),
        primaryFixed = Color(0xFFFFDCC2),
        primaryFixedDim = Color(0xFFFFB77A),
        onPrimaryFixed = Color(0xFF2E1500),
        onPrimaryFixedVariant = Color(0xFF6D3A00),
        secondaryFixed = Color(0xFFDEE0FF),
        secondaryFixedDim = Color(0xFFBAC3FF),
        onSecondaryFixed = Color(0xFF00105B),
        onSecondaryFixedVariant = Color(0xFF2F3F92),
        tertiaryFixed = Color(0xFFFFDEAC),
        tertiaryFixedDim = Color(0xFFFFBA38),
        onTertiaryFixed = Color(0xFF281900),
        onTertiaryFixedVariant = Color(0xFF604100),
    )

val CalmLightColorScheme: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF9A5200),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDCC2),
        onPrimaryContainer = Color(0xFF331800),
        secondary = Color(0xFF3F51B5),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDEE0FF),
        onSecondaryContainer = Color(0xFF0D1B6E),
        tertiary = Color(0xFF855400),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDEAC),
        onTertiaryContainer = Color(0xFF2B1900),
        background = Color(0xFFF6F4F0),
        onBackground = Color(0xFF1A1A1C),
        surface = Color(0xFFF6F4F0),
        onSurface = Color(0xFF1A1A1C),
        surfaceVariant = Color(0xFFE6E1D9),
        onSurfaceVariant = Color(0xFF5A4E44),
        surfaceDim = Color(0xFFDFDAD2),
        surfaceBright = Color(0xFFFCFBF8),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF0EDE7),
        surfaceContainer = Color(0xFFEAE6DF),
        surfaceContainerHigh = Color(0xFFE3DFD7),
        surfaceContainerHighest = Color(0xFFDCD7CE),
        outline = Color(0xFF847568),
        outlineVariant = Color(0xFFCFC6BC),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        inverseSurface = Color(0xFF2E2E30),
        inverseOnSurface = Color(0xFFF2F0EC),
        inversePrimary = Color(0xFFFFB87B),
        scrim = Color(0xFF000000),
        surfaceTint = Color(0xFF9A5200),
        primaryFixed = Color(0xFFFFDCC2),
        primaryFixedDim = Color(0xFFFFB77A),
        onPrimaryFixed = Color(0xFF2E1500),
        onPrimaryFixedVariant = Color(0xFF6D3A00),
        secondaryFixed = Color(0xFFDEE0FF),
        secondaryFixedDim = Color(0xFFBAC3FF),
        onSecondaryFixed = Color(0xFF00105B),
        onSecondaryFixedVariant = Color(0xFF2F3F92),
        tertiaryFixed = Color(0xFFFFDEAC),
        tertiaryFixedDim = Color(0xFFFFBA38),
        onTertiaryFixed = Color(0xFF281900),
        onTertiaryFixedVariant = Color(0xFF604100),
    )

/**
 * Closed Night-safe ("590 nm" palette name) scheme (plan 0004 §0.2 gate 1, §3.1, U1.2):
 * pure `#000000` background/surface, `#E05A00` readable primary & secondary text (>= 4.5:1 against
 * `#000000`), `#C85A00` accent and essential control outline, `#6E3200` decorative hairline,
 * strictly zero blue channel (`B == 0`) and capped green channel (`G <= 0x5A`).
 */
val NightAmberColorScheme: ColorScheme =
    darkColorScheme(
        primary = NightSafeAccent,
        onPrimary = NightSafeBackground,
        primaryContainer = Color(0xFF1A0900),
        onPrimaryContainer = NightSafePrimaryText,
        secondary = NightSafeAccent,
        onSecondary = NightSafeBackground,
        secondaryContainer = Color(0xFF140700),
        onSecondaryContainer = NightSafePrimaryText,
        tertiary = NightSafeAccent,
        onTertiary = NightSafeBackground,
        tertiaryContainer = Color(0xFF170800),
        onTertiaryContainer = NightSafePrimaryText,
        background = NightSafeBackground,
        onBackground = NightSafePrimaryText,
        surface = NightSafeBackground,
        onSurface = NightSafePrimaryText,
        surfaceVariant = Color(0xFF140700),
        onSurfaceVariant = NightSafePrimaryText,
        surfaceDim = NightSafeBackground,
        surfaceBright = NightSafeBackground,
        surfaceContainerLowest = NightSafeBackground,
        surfaceContainerLow = Color(0xFF0D0400),
        surfaceContainer = Color(0xFF120600),
        surfaceContainerHigh = Color(0xFF170800),
        surfaceContainerHighest = Color(0xFF1F0A00),
        outline = NightSafeAccent,
        outlineVariant = NightSafeHairline,
        error = NightSafeError,
        onError = NightSafeBackground,
        errorContainer = Color(0xFF1A0500),
        onErrorContainer = NightSafeError,
        inverseSurface = NightSafePrimaryText,
        inverseOnSurface = NightSafeBackground,
        inversePrimary = NightSafeBackground,
        scrim = NightSafeBackground,
        surfaceTint = NightSafeAccent,
        primaryFixed = NightSafePrimaryText,
        primaryFixedDim = NightSafeAccent,
        onPrimaryFixed = NightSafeBackground,
        onPrimaryFixedVariant = Color(0xFF1A0900),
        secondaryFixed = NightSafePrimaryText,
        secondaryFixedDim = NightSafeAccent,
        onSecondaryFixed = NightSafeBackground,
        onSecondaryFixedVariant = Color(0xFF140700),
        tertiaryFixed = NightSafePrimaryText,
        tertiaryFixedDim = NightSafeAccent,
        onTertiaryFixed = NightSafeBackground,
        onTertiaryFixedVariant = Color(0xFF170800),
    )

/** Zero-photon black operation scheme (`LightPolicy.BLACK`): every app-owned token is `#000000`. */
val BlackColorScheme: ColorScheme =
    darkColorScheme(
        primary = Color.Black,
        onPrimary = Color.Black,
        primaryContainer = Color.Black,
        onPrimaryContainer = Color.Black,
        secondary = Color.Black,
        onSecondary = Color.Black,
        secondaryContainer = Color.Black,
        onSecondaryContainer = Color.Black,
        tertiary = Color.Black,
        onTertiary = Color.Black,
        tertiaryContainer = Color.Black,
        onTertiaryContainer = Color.Black,
        background = Color.Black,
        onBackground = Color.Black,
        surface = Color.Black,
        onSurface = Color.Black,
        surfaceVariant = Color.Black,
        onSurfaceVariant = Color.Black,
        surfaceDim = Color.Black,
        surfaceBright = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black,
        surfaceContainer = Color.Black,
        surfaceContainerHigh = Color.Black,
        surfaceContainerHighest = Color.Black,
        outline = Color.Black,
        outlineVariant = Color.Black,
        error = Color.Black,
        onError = Color.Black,
        errorContainer = Color.Black,
        onErrorContainer = Color.Black,
        inverseSurface = Color.Black,
        inverseOnSurface = Color.Black,
        inversePrimary = Color.Black,
        scrim = Color.Black,
        surfaceTint = Color.Black,
        primaryFixed = Color.Black,
        primaryFixedDim = Color.Black,
        onPrimaryFixed = Color.Black,
        onPrimaryFixedVariant = Color.Black,
        secondaryFixed = Color.Black,
        secondaryFixedDim = Color.Black,
        onSecondaryFixed = Color.Black,
        onSecondaryFixedVariant = Color.Black,
        tertiaryFixed = Color.Black,
        tertiaryFixedDim = Color.Black,
        onTertiaryFixed = Color.Black,
        onTertiaryFixedVariant = Color.Black,
    )

@Immutable
data class ZenColors(
    val veilBackground: Color,
    val veilContent: Color,
    val ringTrack: Color,
    val ringStageProgress: Color,
    val ringSequenceProgress: Color,
    val ringBreathingGlow: Color,
    val stageTimed: Color,
    val stageCount: Color,
    val stageOpenHorizon: Color,
    val amberWarning: Color,
    val cardBorder: Color,
    val hairline: Color,
    val recessedWell: Color,
    val amberAccent: Color,
    val indigoAccent: Color,
    val hypnoAwake: Color,
    val hypnoRem: Color,
    val hypnoLight: Color,
    val hypnoDeep: Color,
    val isNightAmber: Boolean,
    val isLight: Boolean,
)

val CalmDarkZenColors =
    ZenColors(
        veilBackground = Color(0xFF000000),
        veilContent = Color(0xFF8A7A6E),
        ringTrack = Color(0xFF292A2C),
        ringStageProgress = Color(0xFFFFB87B),
        ringSequenceProgress = Color(0xFFFF8F00),
        ringBreathingGlow = Color(0xFFFFBB3B),
        stageTimed = Color(0xFFFFB87B),
        stageCount = Color(0xFFFF8F00),
        stageOpenHorizon = Color(0xFF7986CB),
        amberWarning = Color(0xFFFFBB3B),
        cardBorder = Color(0xFF2B2D31),
        hairline = Color(0xFF564334),
        recessedWell = Color(0xFF0D0E10),
        amberAccent = Color(0xFFFF8F00),
        indigoAccent = Color(0xFF5C6BC0),
        hypnoAwake = Color(0xFFFFB4AB),
        hypnoRem = Color(0xFFFFB87B),
        hypnoLight = Color(0xFF5E626B),
        hypnoDeep = Color(0xFF5C6BC0),
        isNightAmber = false,
        isLight = false,
    )

val CalmLightZenColors =
    ZenColors(
        veilBackground = Color(0xFF000000),
        veilContent = Color(0xFF8A7A6E),
        ringTrack = Color(0xFFDCD7CE),
        ringStageProgress = Color(0xFF9A5200),
        ringSequenceProgress = Color(0xFFC46D00),
        ringBreathingGlow = Color(0xFFB87400),
        stageTimed = Color(0xFF9A5200),
        stageCount = Color(0xFFC46D00),
        stageOpenHorizon = Color(0xFF3F51B5),
        amberWarning = Color(0xFFB36B1E),
        cardBorder = Color(0xFFD4CFC7),
        hairline = Color(0xFFCFC6BC),
        recessedWell = Color(0xFFE7E3DC),
        amberAccent = Color(0xFF9A5200),
        indigoAccent = Color(0xFF3F51B5),
        hypnoAwake = Color(0xFFBA1A1A),
        hypnoRem = Color(0xFF9A5200),
        hypnoLight = Color(0xFF7D828C),
        hypnoDeep = Color(0xFF3F51B5),
        isNightAmber = false,
        isLight = true,
    )

val NightAmberZenColors =
    ZenColors(
        veilBackground = NightSafeBackground,
        veilContent = NightSafePrimaryText,
        ringTrack = Color(0xFF1F0A00),
        ringStageProgress = NightSafeAccent,
        ringSequenceProgress = NightSafeHairline,
        ringBreathingGlow = Color(0xFFA84A00),
        stageTimed = NightSafeAccent,
        stageCount = Color(0xFFA84A00),
        stageOpenHorizon = Color(0xFF8A3B00),
        amberWarning = NightSafeError,
        cardBorder = NightSafeHairline,
        hairline = NightSafeHairline,
        recessedWell = Color(0xFF0D0400),
        amberAccent = NightSafeAccent,
        indigoAccent = NightSafeAccent,
        hypnoAwake = NightSafeError,
        hypnoRem = NightSafePrimaryText,
        hypnoLight = NightSafeHairline,
        hypnoDeep = Color(0xFFA84A00),
        isNightAmber = true,
        isLight = false,
    )

val BlackZenColors =
    ZenColors(
        veilBackground = Color.Black,
        veilContent = Color.Black,
        ringTrack = Color.Black,
        ringStageProgress = Color.Black,
        ringSequenceProgress = Color.Black,
        ringBreathingGlow = Color.Black,
        stageTimed = Color.Black,
        stageCount = Color.Black,
        stageOpenHorizon = Color.Black,
        amberWarning = Color.Black,
        cardBorder = Color.Black,
        hairline = Color.Black,
        recessedWell = Color.Black,
        amberAccent = Color.Black,
        indigoAccent = Color.Black,
        hypnoAwake = Color.Black,
        hypnoRem = Color.Black,
        hypnoLight = Color.Black,
        hypnoDeep = Color.Black,
        isNightAmber = true,
        isLight = false,
    )

val LocalZenColors = staticCompositionLocalOf { CalmDarkZenColors }

/** WCAG 2.1 relative luminance for an opaque sRGB [color]. */
fun wcagRelativeLuminance(color: Color): Double {
    fun linearize(channel: Float): Double {
        val c = channel.coerceIn(0f, 1f).toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    val r = linearize(color.red)
    val g = linearize(color.green)
    val b = linearize(color.blue)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** WCAG 2.1 contrast ratio (`1.0..21.0`) between two opaque sRGB colors. */
fun wcagContrastRatio(foreground: Color, background: Color): Double {
    val l1 = wcagRelativeLuminance(foreground)
    val l2 = wcagRelativeLuminance(background)
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
}
