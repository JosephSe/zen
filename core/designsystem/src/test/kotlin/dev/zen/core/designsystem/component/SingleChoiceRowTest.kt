package dev.zen.core.designsystem.component

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.designsystem.theme.ZenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Three choices side by side clipped at 200 % font on a small phone; there they stack. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class SingleChoiceRowTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val options = listOf("Tone", "Vibration", "Tone and vibration")

    private fun show(fontScale: Float): () -> String {
        var selected by mutableStateOf(options.first())
        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ZenTheme {
                    SingleChoiceRow(
                        options = options,
                        selected = selected,
                        onSelect = { selected = it },
                        label = { it },
                        optionModifier = { Modifier.testTag("option_$it") },
                    )
                }
            }
        }
        return { selected }
    }

    private fun top(option: String) = composeTestRule.onNodeWithTag("option_$option").getUnclippedBoundsInRoot().top

    @Test
    fun atNormalSize_theChoicesSitSideBySide() {
        show(fontScale = 1f)
        assertThat(options.map(::top).distinct()).hasSize(1)
    }

    @Test
    fun atDoubleFontScale_theChoicesStack_asRadioButtons_andStillSelect() {
        val selected = show(fontScale = 2f)
        val tops = options.map(::top)
        assertThat(tops).isInStrictOrder()

        composeTestRule.onNodeWithTag("option_Vibration").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performClick()
        composeTestRule.onNodeWithTag("option_Vibration").assertIsSelected()
        assertThat(selected()).isEqualTo("Vibration")
    }
}
