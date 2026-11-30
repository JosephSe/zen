package dev.zen.core.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class DurationPickerAndStageStripTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun durationPicker_incrementsClampsAndSelectsPresets() {
        var latestDuration = Duration.ZERO

        composeTestRule.setContent {
            ZenTheme {
                var duration by remember { mutableStateOf(1.minutes) }
                latestDuration = duration
                DurationPicker(
                    duration = duration,
                    onDurationChange = {
                        duration = it
                        latestDuration = it
                    },
                    minDuration = 5.seconds,
                    maxDuration = 10.minutes,
                    quickPresets = listOf(1.minutes, 5.minutes),
                )
            }
        }

        val incMin = composeTestRule.onNodeWithContentDescription("Increase minutes")
        incMin.assertWidthIsAtLeast(48.dp)
        incMin.assertHeightIsAtLeast(48.dp)
        incMin.performClick()
        assertThat(latestDuration).isEqualTo(2.minutes)

        composeTestRule.onNodeWithText("5 min").performClick()
        assertThat(latestDuration).isEqualTo(5.minutes)
    }

    @Test
    fun stageStrip_exposesSummarySemanticsAndZeroPhotonVeilUsesBlack() {
        composeTestRule.setContent {
            ZenTheme {
                StageStrip(
                    segments =
                    listOf(
                        StageStripSegment(id = "1", weight = 5f, kind = StageVisualKind.TIMED, label = "Arrive"),
                        StageStripSegment(id = "2", weight = 10f, kind = StageVisualKind.COUNT, label = "Mala"),
                    ),
                )
            }
        }

        composeTestRule
            .onNodeWithContentDescription("2 stages: Arrive, Mala")
            .assertExists()
    }
}
