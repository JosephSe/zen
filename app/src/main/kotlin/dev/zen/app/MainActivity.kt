package dev.zen.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import dev.zen.app.navigation.ZenNavHost
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.designsystem.theme.ZenTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var featureEntries: Set<@JvmSuppressWildcards FeatureEntry>

    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by mainViewModel.settings.collectAsStateWithLifecycle()
            val navController = rememberNavController()

            ZenTheme(
                themeMode = settings.theme,
                autoNightAmber = settings.autoNightAmber,
            ) {
                val view = LocalView.current
                val isLight = ZenTheme.colors.isLight
                if (!view.isInEditMode) {
                    SideEffect {
                        val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
                        val controller = WindowCompat.getInsetsController(window, view)
                        controller.isAppearanceLightStatusBars = isLight
                        controller.isAppearanceLightNavigationBars = isLight
                    }
                }

                ZenNavHost(
                    navController = navController,
                    featureEntries = featureEntries,
                )
            }
        }
    }
}
