package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import dev.zen.core.audio.AudioRouteInfo
import dev.zen.core.common.AudioOutput
import org.junit.Test

class CalibrationFingerprintTest {
    private val profile =
        AcousticProfile(
            id = 1L,
            name = "Next to Pillow",
            totemSoundId = "totem_theta_shimmer",
            whisperFloorDb = -42f,
            cueBoostDb = 3f,
            calibratedStreamStep = 2,
            audioOutput = AudioOutput.ALARM,
        )

    private val speaker = AudioRouteInfo.PHONE_SPEAKER
    private val earbuds = AudioRouteInfo(routeId = "bt:pixel buds", label = "Bluetooth (Pixel Buds)", isExternal = true)

    private val fingerprint =
        CalibrationFingerprint(
            routeId = speaker.routeId,
            routeLabel = speaker.label,
            audioOutputName = AudioOutput.ALARM.name,
            streamStep = 2,
            soundId = "totem_theta_shimmer",
            placementModeName = PlacementMode.MATTRESS_PILLOW.name,
        )

    @Test
    fun exactMatch_returnsMatched() {
        val match =
            CalibrationFingerprintMatcher.evaluate(
                saved = fingerprint,
                profile = profile,
                currentRoute = speaker,
                currentStreamStep = 2,
                currentPlacement = PlacementMode.MATTRESS_PILLOW,
            )
        assertThat(match).isEqualTo(CalibrationMatch.Matched)
    }

    @Test
    fun routeStreamToneOrPlacementChange_invalidatesCalibration() {
        assertThat(
            CalibrationFingerprintMatcher.evaluate(fingerprint, profile, earbuds, 2, PlacementMode.MATTRESS_PILLOW),
        ).isInstanceOf(CalibrationMatch.Mismatch::class.java)

        assertThat(
            CalibrationFingerprintMatcher.evaluate(fingerprint, profile, speaker, 4, PlacementMode.MATTRESS_PILLOW),
        ).isInstanceOf(CalibrationMatch.Mismatch::class.java)

        assertThat(
            CalibrationFingerprintMatcher.evaluate(
                fingerprint,
                profile.copy(totemSoundId = "totem_crystal_drop"),
                speaker,
                2,
                PlacementMode.MATTRESS_PILLOW,
            ),
        ).isInstanceOf(CalibrationMatch.Mismatch::class.java)

        assertThat(
            CalibrationFingerprintMatcher.evaluate(fingerprint, profile, speaker, 2, PlacementMode.NIGHTSTAND),
        ).isInstanceOf(CalibrationMatch.Mismatch::class.java)
    }

    @Test
    fun audibilityBracket_flagsDivergenceOver6DbAndAlwaysKeepsQuieterFloor() {
        val stable = AudibilityBracketResult.evaluate(firstPassDb = -42f, secondPassDb = -39f)
        assertThat(stable.diverged).isFalse()
        assertThat(stable.quieterFloorDb).isEqualTo(-42f)
        assertThat(stable.louderFloorDb).isEqualTo(-39f)

        val diverged = AudibilityBracketResult.evaluate(firstPassDb = -42f, secondPassDb = -33f)
        assertThat(diverged.diverged).isTrue()
        assertThat(diverged.spreadDb).isEqualTo(9f)
        assertThat(diverged.quieterFloorDb).isEqualTo(-42f)
    }

    @Test
    fun codec_roundTripsAndIgnoresMalformedJson() {
        val encoded = CalibrationFingerprintCodec.put("", 7L, fingerprint)
        assertThat(CalibrationFingerprintCodec.decode(encoded)[7L]).isEqualTo(fingerprint)
        assertThat(CalibrationFingerprintCodec.decode("not-valid-json")).isEmpty()
    }
}
