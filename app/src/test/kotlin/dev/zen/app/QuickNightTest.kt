package dev.zen.app

import com.google.common.truth.Truth.assertThat
import dev.zen.app.ui.home.NightLevel
import dev.zen.app.ui.home.quickNightConfig
import dev.zen.core.datastore.ZenSettings
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.CueKind
import dev.zen.feature.liminal.domain.LiminalTimeline
import org.junit.Test

class QuickNightTest {
    private val saved = ZenSettings(nightPulses = 3, nightConditioning = true)

    private fun cues(level: NightLevel, settings: ZenSettings = saved) =
        LiminalTimeline.start(
            quickNightConfig(level, settings, AcousticProfile(1, "Bedside"), wristAllowed = false),
            nowElapsed = 100L,
            nowWall = 0L,
        ).pendingCues.map { it.kind }

    @Test
    fun oneCueSchedulesOnlyOneGhostWithoutChangingStandard() {
        assertThat(cues(NightLevel.ONE)).containsExactly(CueKind.GHOST)
        val standard = cues(NightLevel.STANDARD)
        assertThat(standard.count { it == CueKind.GHOST }).isEqualTo(9)
        assertThat(standard.count { it == CueKind.CONDITIONING }).isEqualTo(4)
    }

    @Test
    fun quietAndSavedSilenceAlwaysWin() {
        assertThat(cues(NightLevel.QUIET)).isEmpty()
        for (level in NightLevel.entries) {
            assertThat(cues(level, saved.copy(captureOnly = true))).isEmpty()
            assertThat(cues(level, saved.copy(liminalWristCue = "WRIST_ONLY"))).isEmpty()
        }
    }
}
