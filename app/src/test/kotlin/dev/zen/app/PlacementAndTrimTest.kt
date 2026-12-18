package dev.zen.app

import com.google.common.truth.Truth.assertThat
import dev.zen.app.ui.home.NightLevel
import dev.zen.app.ui.home.effectivePlacement
import dev.zen.app.ui.home.quickNightConfig
import dev.zen.core.datastore.ZenSettings
import dev.zen.feature.liminal.domain.AcousticLevels
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CalibrationFingerprint
import dev.zen.feature.liminal.domain.PlacementMode
import org.junit.Test

class PlacementAndTrimTest {
    @Test
    fun savedNightstandWinsOverTheCalibratedMattress() {
        val profile = AcousticProfile(
            id = 1,
            name = "Bed",
            calibration = CalibrationFingerprint(
                routeId = "phone",
                routeLabel = "Phone",
                audioOutputName = "ALARM",
                streamStep = 1,
                soundId = "totem_theta_shimmer",
                placementModeName = "MATTRESS_PILLOW",
            ),
        )
        assertThat(effectivePlacement("NIGHTSTAND", profile.calibratedPlacement)).isEqualTo(PlacementMode.NIGHTSTAND)
        val plan = quickNightConfig(
            NightLevel.ONE,
            ZenSettings(liminalPlacement = "NIGHTSTAND", nightWindows = 1),
            profile,
            wristAllowed = false,
            chimeSlot = 0,
        )
        assertThat(plan.placementMode).isEqualTo(PlacementMode.NIGHTSTAND)
        assertThat(profile.calibratedPlacement).isEqualTo(PlacementMode.MATTRESS_PILLOW)
    }

    @Test
    fun trimLowersTheRunLevelWithoutClampingDistinctRequestsTogether() {
        val profile = AcousticProfile(id = 1, name = "Bed", whisperFloorDb = -36f, cueBoostDb = 2f)
        val three = profile.withRunTrim(-3)
        val six = profile.withRunTrim(-6)
        assertThat(three.cueLevelDb).isEqualTo(-37f)
        assertThat(six.cueLevelDb).isEqualTo(-40f)
        assertThat(profile.cueLevelDb).isEqualTo(-34f)
        assertThat(profile.cueBoostDb).isEqualTo(2f)
        val floor = AcousticProfile(id = 1, name = "Bed", whisperFloorDb = -54f, cueBoostDb = -1f)
        assertThat(AcousticLevels.achievedTrimDb(floor.whisperFloorDb, floor.cueBoostDb, -6)).isEqualTo(0)
    }

    @Test
    fun revokedMicrophoneDropsVoiceRecallFromThePreview() {
        val settings = ZenSettings(liminalVoiceRecall = true)
        val profile = AcousticProfile(1, "Bed")
        val granted = quickNightConfig(NightLevel.STANDARD, settings, profile, wristAllowed = false, micGranted = true)
        val revoked = quickNightConfig(NightLevel.STANDARD, settings, profile, wristAllowed = false, micGranted = false)
        assertThat(granted.voiceRecall).isTrue()
        assertThat(revoked.voiceRecall).isFalse()
    }
}
