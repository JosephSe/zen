package dev.zen.core.designsystem.component

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImmersiveSafeInsetsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun showContent() {
        composeTestRule.setContent {
            Box(Modifier.fillMaxSize().testTag("root")) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.immersiveSafe).testTag("content"))
            }
        }
    }

    /** Immersive mode: bars hidden (zero visible insets), punch-hole camera still at the top. */
    private fun dispatch(statusBar: Int, cutout: Int, navBar: Int, barsVisible: Boolean) {
        val builder =
            WindowInsetsCompat
                .Builder()
                .setInsets(Type.displayCutout(), Insets.of(0, cutout, 0, 0))
                .setInsetsIgnoringVisibility(Type.statusBars(), Insets.of(0, statusBar, 0, 0))
                .setInsetsIgnoringVisibility(Type.navigationBars(), Insets.of(0, 0, 0, navBar))
                .setInsets(Type.statusBars(), if (barsVisible) Insets.of(0, statusBar, 0, 0) else Insets.NONE)
                .setInsets(Type.navigationBars(), if (barsVisible) Insets.of(0, 0, 0, navBar) else Insets.NONE)
                .setVisible(Type.statusBars(), barsVisible)
                .setVisible(Type.navigationBars(), barsVisible)
        composeTestRule.runOnUiThread {
            val content = composeTestRule.activity.findViewById<ViewGroup>(android.R.id.content)
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), builder.build())
        }
        composeTestRule.waitForIdle()
    }

    private fun contentBounds() = composeTestRule.onNodeWithTag("content").fetchSemanticsNode().boundsInRoot

    private fun rootHeight() = composeTestRule.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot.height

    @Test
    fun hiddenBars_stillKeepContentBelowTheCameraCutout() {
        showContent()

        dispatch(statusBar = 60, cutout = 120, navBar = 48, barsVisible = false)

        assertThat(contentBounds().top).isEqualTo(120f)
        assertThat(rootHeight() - contentBounds().bottom).isEqualTo(48f)
    }

    @Test
    fun transientBars_doNotShiftTheLayout() {
        showContent()

        dispatch(statusBar = 140, cutout = 120, navBar = 48, barsVisible = false)
        val hidden = contentBounds()
        dispatch(statusBar = 140, cutout = 120, navBar = 48, barsVisible = true)

        assertThat(hidden.top).isEqualTo(140f)
        assertThat(contentBounds()).isEqualTo(hidden)
    }
}
