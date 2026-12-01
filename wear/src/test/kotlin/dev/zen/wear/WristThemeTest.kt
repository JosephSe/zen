package dev.zen.wear

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WristThemeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    // The default Wear theme opens on a light window for a frame: a flash in a dark bedroom.
    @Test
    fun theAppOpensOnPureBlack() {
        assertThat(app.applicationInfo.theme).isEqualTo(R.style.Theme_Zen_Wrist)

        val theme = app.resources.newTheme().apply { applyStyle(R.style.Theme_Zen_Wrist, true) }
        val window = theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground)).use { it.getDrawable(0) }

        assertThat((window as ColorDrawable).color).isEqualTo(Color.BLACK)
    }
}
