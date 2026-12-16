package dev.zen.core.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BellCatalogTest {
    @Test
    fun carryHasPinnedIdentityAndSeparateStrikeFreeAssets() {
        val bowls = ResonanceCatalog.bowls
        assertThat(bowls.map(ResonanceCatalog::pitch)).containsExactly("C3", "E♭3", "G3", "B♭3").inOrder()
        assertThat(bowls[2].contentHash).isEqualTo("8ee51d2f1c6a1fcae0bafda2ecf02957c89c0faf3ba0d6a3d8b552fe6998ff1f")
        assertThat(bowls.map { it.contentHash }.distinct()).hasSize(4)
        bowls.forEach { bowl ->
            assertThat(ResonanceCatalog.decode(bowl.encode())).isEqualTo(bowl)
            assertThat(ResonanceCatalog.decode(bowl.copy(synthVersion = 2).encode())).isNull()
            assertThat(BellCatalog.resolveTotem(bowl.soundId).id).isEqualTo(bowl.soundId)
            assertThat(BellCatalog.resolve(bowl.soundId).rawResId).isNotEqualTo(BellCatalog.resolve(bowl.sourceSoundId).rawResId)
        }
    }

    @Test
    fun idsAreStableAndUnique() {
        assertThat(BellCatalog.sounds.map { it.id })
            .containsExactly(
                "bowl_soft",
                "bowl_bright",
                "gong_temple",
                "chime_wood",
                "bell_tingsha",
                "bowl_c3",
                "bowl_eb3",
                "bowl_g3",
                "bowl_bb3",
            ).inOrder()
        assertThat(BellCatalog.sounds.map { it.rawResId }.toSet()).hasSize(BellCatalog.sounds.size)
    }

    @Test
    fun harmonicLadder_isFourPickableBowlsLowestFirst() {
        assertThat(BellCatalog.harmonicLadder).containsExactly("bowl_c3", "bowl_eb3", "bowl_g3", "bowl_bb3").inOrder()
        assertThat(BellCatalog.sounds.map { it.id }).containsAtLeastElementsIn(BellCatalog.harmonicLadder)
        assertThat(BellCatalog.resolve("bowl_g3").rawResId).isEqualTo(R.raw.bowl_g3)
        assertThat(BellCatalog.displayName("bowl_eb3")).isEqualTo("Ladder bowl E\u266D")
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
