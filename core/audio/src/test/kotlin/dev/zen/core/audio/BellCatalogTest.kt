package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BellCatalogTest {
    @Test
    fun idsAreStableAndUnique() {
        assertThat(BellCatalog.sounds.map { it.id })
            .containsExactly("bowl_soft", "bowl_bright", "gong_temple", "chime_wood", "bell_tingsha")
            .inOrder()
        assertThat(BellCatalog.sounds.map { it.rawResId }.toSet()).hasSize(BellCatalog.sounds.size)
    }

    @Test
    fun totems_areSeparateFromBellsAndResolvable() {
        assertThat(BellCatalog.totems.map { it.id })
            .containsExactly("totem_theta_shimmer", "totem_crystal_drop", "totem_distant_bowl")
            .inOrder()
        assertThat(BellCatalog.sounds.map { it.id }).containsNoneIn(BellCatalog.totems.map { it.id })
        val allRaw = (BellCatalog.sounds + BellCatalog.totems).map { it.rawResId }
        assertThat(allRaw.toSet()).hasSize(allRaw.size)

        assertThat(BellCatalog.resolve("totem_crystal_drop").rawResId).isEqualTo(R.raw.totem_crystal_drop)
        assertThat(BellCatalog.isTotem("totem_distant_bowl")).isTrue()
        assertThat(BellCatalog.isTotem("bowl_soft")).isFalse()
        assertThat(BellCatalog.displayName("totem_theta_shimmer")).isEqualTo("Theta shimmer")
        assertThat(BellCatalog.resolveTotem("bowl_soft").id).isEqualTo(BellCatalog.TOTEM_THETA_SHIMMER)
    }

    @Test
    fun resolve_fallsBackToSoftBowl() {
        assertThat(BellCatalog.resolve("gong_temple").rawResId).isEqualTo(R.raw.gong_temple)
        assertThat(BellCatalog.resolve("nope").id).isEqualTo(BellCatalog.BOWL_SOFT)
    }
}
