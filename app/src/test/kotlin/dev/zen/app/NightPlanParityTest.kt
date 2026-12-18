package dev.zen.app

import com.google.common.truth.Truth.assertThat
import dev.zen.app.ui.home.NightLevel
import dev.zen.app.ui.home.quickNightConfig
import dev.zen.core.datastore.ZenSettings
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.PlacementMode
import dev.zen.feature.liminal.ui.setup.NightChoices
import dev.zen.feature.liminal.ui.setup.NightSetupViewModel
import org.junit.Test

class NightPlanParityTest {
    @Test
    fun homeAndSetupBuildTheSameOneChimePlan() {
        val settings = ZenSettings(
            nightPulses = 2,
            nightConditioning = true,
            cutoffMinute = 390,
            nightWindows = 1,
            singleChimeSlot = 2,
            liminalSilenceGateMinutes = 300,
            silentGlyphs = true,
        )
        val profile = AcousticProfile(4, "Pillow", whisperFloorDb = -42f)
        val home = quickNightConfig(NightLevel.ONE, settings, profile, wristAllowed = true, chimeSlot = 2)
        val setup = NightSetupViewModel.config(
            NightChoices(
                mode = LiminalMode.PASSIVE_TLR,
                placement = profile.calibratedPlacement,
                conditioning = settings.nightConditioning,
                glyphs = settings.silentGlyphs,
                silenceGateMinutes = settings.liminalSilenceGateMinutes,
                pulses = settings.nightPulses,
                cutoffMinute = settings.cutoffMinute,
                windows = 1,
                chimeSlot = 2,
            ),
            profile,
            micGranted = true,
            wristAllowed = true,
        )
        assertThat(setup).isEqualTo(home)
        assertThat(home.singleChimeSlot).isEqualTo(if (dev.zen.core.common.BuildConfig.LATE_CHIME) 2 else 0)
        assertThat(home.cueWindowCount).isEqualTo(1)
        assertThat(home.runBedtimeConditioning).isFalse()
        assertThat(home.placementMode).isEqualTo(PlacementMode.MATTRESS_PILLOW)
    }
}
