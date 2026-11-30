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
    fun resolve_fallsBackToSoftBowl() {
        assertThat(BellCatalog.resolve("gong_temple").rawResId).isEqualTo(R.raw.gong_temple)
        assertThat(BellCatalog.resolve("nope").id).isEqualTo(BellCatalog.BOWL_SOFT)
    }
}
