package dev.zen.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import dev.zen.app.ui.home.HomeRouteScreen
import dev.zen.app.ui.home.HomeViewModel
import dev.zen.app.ui.settings.SettingsRouteScreen
import dev.zen.app.ui.settings.SettingsViewModel
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.designsystem.FeatureEntry

@Composable
fun ZenNavHost(
    navController: NavHostController,
    featureEntries: Set<FeatureEntry>,
    modifier: Modifier = Modifier,
    onReturnToActiveSession: (ActivePracticeType) -> Unit = {},
    onOpenWatchSetup: () -> Unit = {},
    registerFeatureGraphs: NavGraphBuilder.(NavHostController) -> Unit = {},
    homeViewModelProvider: @Composable () -> HomeViewModel = { hiltViewModel() },
    settingsViewModelProvider: @Composable () -> SettingsViewModel = { hiltViewModel() },
) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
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
