package dev.zen.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import dev.zen.app.ui.home.HomeRouteScreen
import dev.zen.app.ui.home.HomeViewModel
import dev.zen.app.ui.settings.SettingsRouteScreen
import dev.zen.app.ui.settings.SettingsViewModel
import dev.zen.app.ui.shell.ZenBottomBar
import dev.zen.app.ui.shell.ZenInstrumentTopBar
import dev.zen.app.ui.shell.ZenTab
import dev.zen.app.ui.shell.toZenTab
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.feature.liminal.navigation.NightHistoryRoute
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.navigation.HistoryRoute
import dev.zen.feature.sequences.navigation.SequenceEditorRoute

@Composable
fun ZenNavHost(
    navController: NavHostController,
    featureEntries: Set<FeatureEntry>,
    modifier: Modifier = Modifier,
    onReturnToActiveSession: (ActivePracticeType) -> Unit = {},
    onOpenWatchSetup: () -> Unit = {},
    onToggleNightAmber: (Boolean) -> Unit = {},
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit = { _, _ -> },
    onCalibrateProfile: (Long) -> Unit = {},
    registerFeatureGraphs: NavGraphBuilder.(NavHostController) -> Unit = {},
    homeViewModelProvider: @Composable () -> HomeViewModel = { hiltViewModel() },
    settingsViewModelProvider: @Composable () -> SettingsViewModel = { hiltViewModel() },
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val activeTab = backStackEntry?.destination.toZenTab()
    val isNightAmber = ZenTheme.colors.isNightAmber

    val selectTab: (ZenTab) -> Unit = { tab ->
        if (tab != activeTab) {
            navController.navigate(tab.route) {
                popUpTo(HomeRoute) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (activeTab != null) {
                val historyAction: (() -> Unit)? =
                    when (activeTab) {
                        ZenTab.SADHANA -> {
                            { navController.navigate(HistoryRoute) }
                        }

                        ZenTab.LIMINAL -> {
                            { navController.navigate(NightHistoryRoute) }
                        }

                        else -> null
                    }
                val historyTag =
                    when (activeTab) {
                        ZenTab.SADHANA -> "sequences_history_button"
                        ZenTab.LIMINAL -> "liminal_history"
                        else -> "topbar_history_button"
                    }
                ZenInstrumentTopBar(
                    activeTab = activeTab,
                    isNightAmber = isNightAmber,
                    onToggleNightAmber = { onToggleNightAmber(isNightAmber) },
                    onOpenSettings = { navController.navigate(SettingsRoute) },
                    onOpenHistory = historyAction,
                    historyTestTag = historyTag,
                )
            }
        },
        bottomBar = {
            if (activeTab != null) {
                ZenBottomBar(
                    activeTab = activeTab,
                    onSelectTab = selectTab,
                )
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                modifier = Modifier.fillMaxSize(),
            ) {
                composable<HomeRoute> {
                    val viewModel = homeViewModelProvider()
                    HomeRouteScreen(
                        viewModel = viewModel,
                        featureEntries = featureEntries,
                        onFeatureClick = { entry ->
                            navController.navigate(entry.startRoute)
                        },
                        onReturnToActiveSession = onReturnToActiveSession,
                        onOpenSettings = {
                            navController.navigate(SettingsRoute)
                        },
                        onStartSequence = onStartSequence,
                        onOpenSequenceEditor = { id -> navController.navigate(SequenceEditorRoute(id.value)) },
                        onOpenLiminalTab = { selectTab(ZenTab.LIMINAL) },
                        onOpenSadhanaTab = { selectTab(ZenTab.SADHANA) },
                        onOpenCalibration = onCalibrateProfile,
                        embeddedInShell = true,
                    )
                }

                composable<SettingsRoute> {
                    val viewModel = settingsViewModelProvider()
                    SettingsRouteScreen(
                        viewModel = viewModel,
                        onBack = {
                            navController.popBackStack()
                        },
                        onOpenWatchSetup = onOpenWatchSetup,
                    )
                }

                registerFeatureGraphs(navController)
            }
        }
    }
}
