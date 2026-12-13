package dev.zen.core.common

/**
 * Closed surface-light policy separated from route topology and theme preference (plan 0004 §2.2, §3.1, U1.2).
 */
enum class LightPolicy {
    /** High-contrast daytime / Studio composition honoring the owner's selected [ThemeMode]. */
    DAY,

    /**
     * Closed `#000000` + amber (`B == 0`, `G <= 0x5A`) composition with dynamic colors, non-night
     * ripples, blue/white selection cursors, Material scrims, and overscroll effects disabled.
     */
    NIGHT_SAFE,

    /** Zero-photon `#000000` black operation surface (`R == G == B == 0` across app-owned pixels). */
    BLACK,
}
