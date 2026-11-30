package dev.zen.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import dev.zen.app.navigation.ZenNavHost
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.navigation.sequencesGraph
import dev.zen.feature.sequences.session.SessionController
import dev.zen.feature.sequences.session.StartResult
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var featureEntries: Set<@JvmSuppressWildcards FeatureEntry>

    @Inject
    lateinit var sessionController: SessionController

    private val mainViewModel: MainViewModel by viewModels()

    /** Sequence waiting on the notification-permission answer; the sit starts either way. */
    private var pendingStart: SequenceId? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            pendingStart?.let(::startSession)
            pendingStart = null
        }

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
                    registerFeatureGraphs = { controller ->
                        sequencesGraph(
                            navController = controller,
                            onStartSession = ::requestSessionStart,
                        )
                    },
                )
            }
        }
    }

    /** Asks for POST_NOTIFICATIONS once (the session's pause/end controls live there), then starts. */
    private fun requestSessionStart(id: SequenceId) {
        val granted = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startSession(id)
        } else {
            pendingStart = id
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun startSession(id: SequenceId) {
        lifecycleScope.launch {
            val message =
                when (sessionController.start(id)) {
                    StartResult.STARTED -> R.string.session_started
                    StartResult.BUSY -> R.string.session_busy
                    StartResult.NOT_FOUND -> R.string.session_not_found
                }
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
        }
    }
}
