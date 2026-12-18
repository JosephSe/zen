package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.testing.NightFixtures.MIN
import dev.zen.feature.liminal.testing.NightFixtures.WALL0
import dev.zen.feature.liminal.testing.NightFixtures.bookmark
import dev.zen.feature.liminal.testing.NightFixtures.chime
import dev.zen.feature.liminal.testing.NightFixtures.record
import org.junit.Test

class NightRecordTest {
    @Test
    fun sweetSpot_isTheLatestChimeWithinTenMinutesBeforeTheBookmark() {
        val early = chime(300, -34f)
        val late = chime(302, -31f, pulse = 2)
        val spots = SweetSpots.find(listOf(early, late, bookmark(305)))
        assertThat(spots).containsExactly(SweetSpot(late, bookmark(305)))
        assertThat(spots.single().leadMs).isEqualTo(3 * MIN)
    }

    @Test
    fun sweetSpot_exactlyTenMinutesCountsButElevenDoesNot() {
        assertThat(SweetSpots.find(listOf(chime(300), bookmark(310)))).hasSize(1)
        assertThat(SweetSpots.find(listOf(chime(300), bookmark(311)))).isEmpty()
    }

    @Test
    fun sweetSpot_chimeAfterTheBookmarkDoesNotCount() {
        assertThat(SweetSpots.find(listOf(bookmark(300), chime(301)))).isEmpty()
    }

    @Test
    fun sweetSpot_twoBookmarksAfterOneChimeYieldOneSpotForTheFirst() {
        val spots = SweetSpots.find(listOf(chime(300), bookmark(302), bookmark(304)))
        assertThat(spots.map { it.bookmark }).containsExactly(bookmark(302))
    }

    @Test
    fun sweetSpot_doesNotBorrowANeighbourVolumeAtTheSameTime() {
        val heard = chime(300, -40f).copy(cueUuid = "heard", eventUuid = "e1")
        val other = chime(300, -12f).copy(cueUuid = "other", deliveryStatus = null, eventUuid = "e2")
        val spots = SweetSpots.find(listOf(other, heard, bookmark(305)))
        assertThat(spots).hasSize(1)
        assertThat(spots.single().cue.levelDb).isEqualTo(-40f)
        assertThat(spots.single().cue.cueUuid).isEqualTo("heard")
    }

    @Test
    fun sweetSpot_ignoresWakeBowlsAndChimesWithoutALevel() {
        val wake = NightLogEvent(NightEventKind.WBTB_WAKE, WALL0 + 300 * MIN, -26f)
        val silent = NightLogEvent(NightEventKind.GHOST_CUE_FIRED, WALL0 + 301 * MIN)
        assertThat(SweetSpots.find(listOf(wake, silent, bookmark(303)))).isEmpty()
    }

    @Test
    fun boostFor_setsTheDefaultChimeToTheCueLevelWithinTheSliderRange() {
        val profile = AcousticProfile(id = 1L, name = "p", whisperFloorDb = -36f, cueBoostDb = 2f)
        assertThat(SweetSpots.boostFor(-32.5f, profile)).isEqualTo(3.5f)
        assertThat(SweetSpots.boostFor(-20f, profile)).isEqualTo(AcousticLevels.MAX_BOOST_DB)
        assertThat(SweetSpots.boostFor(-40f, profile)).isEqualTo(AcousticLevels.MIN_BOOST_DB)
    }

    // The confirmation reported the chime's level even when the boost was capped below it.
    @Test
    fun adoptedLevel_isWhatTheProfileWillActuallyChimeAt() {
        val profile = AcousticProfile(id = 1L, name = "p", whisperFloorDb = -36f, cueBoostDb = 2f)
        assertThat(SweetSpots.adoptedLevel(-32.5f, profile)).isEqualTo(-32.5f)
        // +16 dB above the floor is capped at +6.
        assertThat(SweetSpots.adoptedLevel(-20f, profile)).isEqualTo(-30f)
        assertThat(SweetSpots.adoptedLevel(-40f, profile)).isEqualTo(-37f)
    }

    @Test
    fun tags_roundTripInDeclarationOrderAndSkipUnknownNames() {
        assertThat(NightTag.format(setOf(NightTag.LUCID_DREAM, NightTag.VIBRATIONS))).isEqualTo("VIBRATIONS,LUCID_DREAM")
        assertThat(NightTag.parse("LUCID_DREAM, VIBRATIONS,BOGUS,")).containsExactly(NightTag.VIBRATIONS, NightTag.LUCID_DREAM)
        assertThat(NightTag.parse("")).isEmpty()
    }

    @Test
    fun lightsOut_isThreeMinutesInWhenConditioningRanOtherwiseTheStart() {
        assertThat(record().lightsOutWall).isEqualTo(WALL0 + 3 * MIN)
        val skipped = record().copy(conditioningCompleted = false)
        assertThat(skipped.lightsOutWall).isEqualTo(WALL0)
        val endedEarly =
            skipped.copy(
                endedWall = WALL0 + MIN,
                events = listOf(NightLogEvent(NightEventKind.CONDITIONING_PULSE, WALL0 + 15_000L)),
            )
        assertThat(endedEarly.lightsOutWall).isEqualTo(WALL0 + MIN)
    }
}
