package dev.zen.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import dev.zen.app.navigation.ZenNavHost
import dev.zen.core.audio.GroundInterference
import dev.zen.core.audio.HapticCuePlayer
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.common.LightPolicy
import dev.zen.core.database.dao.SequenceDao
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.liminal.navigation.CalibrationRoute
import dev.zen.feature.liminal.navigation.NightRoute
import dev.zen.feature.liminal.navigation.NightSetupRoute
import dev.zen.feature.liminal.navigation.liminalGraph
import dev.zen.feature.liminal.navigation.navigateToInsights
import dev.zen.feature.liminal.navigation.navigateToNight
import dev.zen.feature.liminal.session.EXTRA_OPEN_NIGHT
import dev.zen.feature.sequences.domain.ArrivalPreludePlan
import dev.zen.feature.sequences.domain.GroundArm
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.domain.SequenceRules
import dev.zen.feature.sequences.navigation.SessionRoute
import dev.zen.feature.sequences.navigation.navigateToSession
import dev.zen.feature.sequences.navigation.sequencesGraph
import dev.zen.feature.sequences.session.EXTRA_OPEN_SESSION
import dev.zen.feature.sequences.session.SessionController
import dev.zen.feature.sequences.session.SessionKeyRouter
import dev.zen.feature.sequences.session.StartResult
import dev.zen.feature.sequences.ui.start.GroundAccess
import dev.zen.feature.sequences.ui.start.LocalArrivalStart
import dev.zen.feature.sequences.ui.start.LocalArrivalTick
import dev.zen.feature.sequences.ui.start.LocalGroundAccess
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var featureEntries: Set<@JvmSuppressWildcards FeatureEntry>

    @Inject
    lateinit var sessionController: SessionController

    @Inject lateinit var arrivalHaptics: HapticCuePlayer

    @Inject
    lateinit var sessionKeyRouter: SessionKeyRouter

    /** "Open the session screen" requests from outside Compose (start result, notification tap). */
    private val openSessionRequests = Channel<Unit>(Channel.CONFLATED)

    /** "Open the night screen" requests (night notification, alarm show intent, Home banner). */
    private val openNightRequests = Channel<Unit>(Channel.CONFLATED)

    /** Health Connect's "why does Zen read sleep?" link: Liminal Insights explains it. */
    private val openInsightsRequests = Channel<Unit>(Channel.CONFLATED)

    private val mainViewModel: MainViewModel by viewModels()

    /** Sequence waiting on the notification-permission answer; the sit starts either way. */
    private var pendingStart: Pair<SequenceId, SadhanaDepth>? = null
    private var pendingArrival: ArrivalPreludePlan? = null
    private var pendingGround: GroundArm? = null

    @Inject lateinit var groundDao: SequenceDao

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            pendingStart?.let { (id, depth) -> startSession(id, depth, pendingArrival, pendingGround) }
            pendingGround = null
            pendingArrival = null
            pendingStart = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A rotation while the notification prompt is up recreates the activity; the answer comes to the new one.
        pendingStart = PendingStartState.restore(savedInstanceState)
        pendingGround = savedInstanceState?.getString("ground")?.let(GroundArm::decode)
        pendingArrival = savedInstanceState?.getString("arrival")?.let(ArrivalPreludePlan::decode)
        enableEdgeToEdge()
        val isFreshLaunch = savedInstanceState == null && intent?.action != Intent.ACTION_VIEW_PERMISSION_USAGE
        if (savedInstanceState == null) handleDeepLink(intent)
        setContent {
            val isLoaded by mainViewModel.isLoaded.collectAsStateWithLifecycle()
            val settings by mainViewModel.settings.collectAsStateWithLifecycle()
            val activePractice by mainViewModel.activePractice.collectAsStateWithLifecycle()

            if (!isLoaded) {
                // Hold a pure #000000 surface until persisted settings emit so Night-safe / Night Amber
                // launches never flash a single frame of CalmDark or CalmLight (plan 0004 U1.2).
                val view = LocalView.current
                if (!view.isInEditMode) {
                    SideEffect {
                        val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
                        val controller = WindowCompat.getInsetsController(window, view)
                        controller.isAppearanceLightStatusBars = false
                        controller.isAppearanceLightNavigationBars = false
                    }
                }
                Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                return@setContent
            }

            val navController = rememberNavController()
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentDestination = backStackEntry?.destination

            var pendingLaunchRecovery by remember {
                mutableStateOf(if (isFreshLaunch) activePractice else ActivePracticeType.NONE)
            }

            LaunchedEffect(pendingLaunchRecovery) {
                when (pendingLaunchRecovery) {
                    ActivePracticeType.SEQUENCE -> navController.navigateToSession()
                    ActivePracticeType.LIMINAL -> navController.navigateToNight()
                    ActivePracticeType.NONE -> Unit
                }
            }

            LaunchedEffect(currentDestination, pendingLaunchRecovery) {
                val arrived =
                    when (pendingLaunchRecovery) {
                        ActivePracticeType.SEQUENCE -> currentDestination?.hasRoute<SessionRoute>() == true
                        ActivePracticeType.LIMINAL -> currentDestination?.hasRoute<NightRoute>() == true
                        ActivePracticeType.NONE -> true
                    }
                if (arrived && pendingLaunchRecovery != ActivePracticeType.NONE) {
                    pendingLaunchRecovery = ActivePracticeType.NONE
                }
            }

            LaunchedEffect(navController) {
                openSessionRequests.receiveAsFlow().collect { navController.navigateToSession() }
            }
            LaunchedEffect(navController) {
                openNightRequests.receiveAsFlow().collect { navController.navigateToNight() }
            }
            LaunchedEffect(navController) {
                openInsightsRequests.receiveAsFlow().collect { navController.navigateToInsights() }
            }

            // A journal night does not force Night Amber. The latch from the live night holds
            // first light, and "Use daytime light" can release it. Opening an older night must
            // not latch the whole app.
            val onActiveNight =
                routeForcesNightSafe(
                    onNightRoute = currentDestination?.hasRoute<NightRoute>() == true,
                    liminalActive = activePractice == ActivePracticeType.LIMINAL,
                )

            LaunchedEffect(onActiveNight) {
                if (onActiveNight && !settings.nightSafeLatched) {
                    mainViewModel.latchNightSafe()
                }
            }

            val routeLightPolicy =
                when {
                    pendingLaunchRecovery != ActivePracticeType.NONE -> LightPolicy.BLACK
                    onActiveNight || currentDestination?.hasRoute<NightSetupRoute>() == true -> LightPolicy.NIGHT_SAFE
                    else -> null
                }

            ZenTheme(
                themeMode = settings.theme,
                autoNightAmber = settings.autoNightAmber,
                nightSafeLatched = settings.nightSafeLatched,
                lightPolicy = routeLightPolicy,
                nightWindowSchedule = settings.nightWindowSchedule,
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

                CompositionLocalProvider(
                    LocalGroundAccess provides if (activePractice == ActivePracticeType.NONE && applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) GroundAccess(groundDao, arrivalHaptics) { id, depth, arm -> requestStart(id, depth, null, arm) } else null,
                    LocalArrivalStart provides { id, depth, plan -> requestStart(id, depth, plan) },
                    LocalArrivalTick provides arrivalHaptics::beadTick,
                ) {
                    ZenNavHost(
                        navController = navController,
                        featureEntries = featureEntries,
                        onOpenWatchSetup = {
                            navController.navigate(NightSetupRoute) { launchSingleTop = true }
                        },
                        onStartSequence = ::requestSessionStart,
                        onCalibrateProfile = { profileId ->
                            navController.navigate(CalibrationRoute(profileId)) { launchSingleTop = true }
                        },
                        onReleaseNightSafeLatch = mainViewModel::releaseNightSafeLatch,
                        onReturnToActiveSession = { practice ->
                            when (practice) {
                                ActivePracticeType.SEQUENCE -> openSessionRequests.trySend(Unit)
                                ActivePracticeType.LIMINAL -> openNightRequests.trySend(Unit)
                                ActivePracticeType.NONE -> Unit
                            }
                        },
                        registerFeatureGraphs = { controller ->
                            sequencesGraph(
                                navController = controller,
                                onStartSession = ::requestSessionStart,
                                embeddedInShell = false,
                            )
                            liminalGraph(
                                navController = controller,
                                embeddedInShell = false,
                            )
                        },
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        PendingStartState.save(outState, pendingStart)
        pendingGround?.let { outState.putString("ground", it.encode()) }
        pendingArrival?.let { outState.putString("arrival", it.encode()) }
    }

    /** Asks for POST_NOTIFICATIONS once (the session's pause/end controls live there), then starts. */
    private fun requestSessionStart(id: SequenceId, depth: SadhanaDepth) = requestStart(id, depth, null)

    private fun requestStart(id: SequenceId, depth: SadhanaDepth, arrival: ArrivalPreludePlan?, ground: GroundArm? = null) {
        val granted = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startSession(id, depth, arrival, ground)
        } else {
            pendingGround = ground
            pendingArrival = arrival
            pendingStart = id to depth
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun startSession(id: SequenceId, depth: SadhanaDepth, arrival: ArrivalPreludePlan?, ground: GroundArm? = null) {
        lifecycleScope.launch {
            val result = if (ground != null) {
                sessionController.startGround(id, depth, ground)
            } else if (arrival == null) {
                sessionController.start(id, depth)
            } else {
                sessionController.startWithArrival(id, depth, arrival)
            }
            when (result) {
                StartResult.GROUND_UNAVAILABLE -> Toast.makeText(this@MainActivity, "Ground Key unavailable. Check the practice and try again.", Toast.LENGTH_LONG).show()

                StartResult.STARTED -> openSessionRequests.trySend(Unit)

                StartResult.BUSY -> {
                    Toast.makeText(this@MainActivity, R.string.session_busy, Toast.LENGTH_LONG).show()
                    // Our own sit is the one running: take the user back to it.
                    if (sessionController.session.value?.runtime?.isFinished == false) openSessionRequests.trySend(Unit)
                }

                StartResult.NOT_FOUND -> Toast.makeText(this@MainActivity, R.string.session_not_found, Toast.LENGTH_LONG).show()

                StartResult.TOO_LONG -> {
                    val text = getString(R.string.session_too_long, SequenceRules.PLAYED_STAGES_MAX)
                    Toast.makeText(this@MainActivity, text, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    /** Volume Down counts a breath only while a Count stage is on screen (plan §4.5); otherwise it changes volume. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        GroundInterference.mark(android.os.SystemClock.elapsedRealtime())
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        GroundInterference.mark(android.os.SystemClock.elapsedRealtime())
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = sessionKeyRouter.dispatch(keyCode, KeyEvent.ACTION_DOWN, event.repeatCount) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = sessionKeyRouter.dispatch(keyCode, KeyEvent.ACTION_UP, event.repeatCount) || super.onKeyUp(keyCode, event)

    private fun handleDeepLink(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_SESSION, false) == true) openSessionRequests.trySend(Unit)
        if (intent?.getBooleanExtra(EXTRA_OPEN_NIGHT, false) == true) openNightRequests.trySend(Unit)
        if (intent?.action == Intent.ACTION_VIEW_PERMISSION_USAGE) openInsightsRequests.trySend(Unit)
    }
}

/** Live night routes stay Night-safe. The journal summary follows the latch instead. */
internal fun routeForcesNightSafe(onNightRoute: Boolean, liminalActive: Boolean): Boolean = onNightRoute || liminalActive
