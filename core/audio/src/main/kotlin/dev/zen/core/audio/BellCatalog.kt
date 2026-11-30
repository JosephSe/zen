package dev.zen.core.audio

/** A synthesized bell sound bundled in `res/raw/` (assets arrive in M3). */
data class BellSound(
    val id: String,
    val displayName: String,
)

/**
 * Stable sound IDs persisted in Room (`*_bell_sound` columns). Never rename an ID once shipped;
 * add new sounds instead.
 */
object BellCatalog {
    const val BOWL_SOFT = "bowl_soft"
    const val BOWL_BRIGHT = "bowl_bright"
    const val GONG_TEMPLE = "gong_temple"
    const val CHIME_WOOD = "chime_wood"
    const val BELL_TINGSHA = "bell_tingsha"

    val sounds: List<BellSound> =
        listOf(
            BellSound(BOWL_SOFT, "Soft bowl"),
            BellSound(BOWL_BRIGHT, "Bright bowl"),
            BellSound(GONG_TEMPLE, "Temple gong"),
            BellSound(CHIME_WOOD, "Wood chime"),
            BellSound(BELL_TINGSHA, "Tingsha"),
        )

    fun displayName(id: String): String = sounds.firstOrNull { it.id == id }?.displayName ?: id

    fun isKnown(id: String): Boolean = sounds.any { it.id == id }
}
