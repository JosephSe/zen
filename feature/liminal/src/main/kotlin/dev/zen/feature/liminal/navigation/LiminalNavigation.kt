package dev.zen.feature.liminal.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import dev.zen.feature.liminal.ui.calibration.CalibrationRouteScreen
import dev.zen.feature.liminal.ui.history.NightHistoryRouteScreen
import dev.zen.feature.liminal.ui.home.LiminalHomeRouteScreen
import dev.zen.feature.liminal.ui.insights.ComparisonRouteScreen
import dev.zen.feature.liminal.ui.insights.InsightsRouteScreen
import dev.zen.feature.liminal.ui.night.NightRouteScreen
import dev.zen.feature.liminal.ui.profile.AcousticProfileRouteScreen
import dev.zen.feature.liminal.ui.setup.NightSetupRouteScreen
import dev.zen.feature.liminal.ui.summary.NightSummaryRouteScreen
import kotlinx.serialization.Serializable

@Serializable
data object LiminalHomeRoute

@Serializable
data class AcousticProfileRoute(val profileId: Long)

@Serializable
data class CalibrationRoute(val profileId: Long)

@Serializable
data object NightSetupRoute

/** The one active night; the screen reads it from `LiminalController`, so the route carries nothing. */
@Serializable
data object NightRoute

/** `sessionId == 0` summarizes the night that just ended. */
@Serializable
data class NightSummaryRoute(val sessionId: Long = 0L)

@Serializable
data object NightHistoryRoute

@Serializable
data object LiminalInsightsRoute

/** Denominator-backed questions across logged nights. */
@Serializable
data object CompareQuestionRoute

/** Tonight's plan, where the optional Pixel Watch is set up. */
fun NavController.navigateToNightSetup() {
    navigate(NightSetupRoute) { launchSingleTop = true }
}

/** Opens (or returns to) the night screen without stacking duplicates. */
fun NavController.navigateToNight() {
    navigate(NightRoute) { launchSingleTop = true }
}

/** Opens Liminal Insights (also where Health Connect's "why does Zen read sleep?" link lands). */
fun NavController.navigateToInsights() {
    navigate(LiminalInsightsRoute) { launchSingleTop = true }
}

/** Registers the Liminal Lab screens. */
fun NavGraphBuilder.liminalGraph(
    navController: NavHostController,
    embeddedInShell: Boolean = false,
) {
    composable<LiminalHomeRoute> {
        if (embeddedInShell) {
            NightSetupRouteScreen(
                viewModel = hiltViewModel(),
                onBack = { navController.popBackStack() },
                onStarted = { navController.navigateToNight() },
                onOpenProfile = { id -> navController.navigate(AcousticProfileRoute(id)) },
                onCalibrate = { id -> navController.navigate(CalibrationRoute(id)) },
                onOpenNight = { navController.navigateToNight() },
                embeddedInShell = true,
            )
        } else {
            LiminalHomeRouteScreen(
                viewModel = hiltViewModel(),
                onBack = { navController.popBackStack() },
                onOpenProfile = { id -> navController.navigate(AcousticProfileRoute(id)) },
                onCalibrate = { id -> navController.navigate(CalibrationRoute(id)) },
                onPlanNight = { navController.navigate(NightSetupRoute) },
                onOpenNight = { navController.navigateToNight() },
                onOpenHistory = { navController.navigate(NightHistoryRoute) },
                onOpenInsights = { navController.navigateToInsights() },
                embeddedInShell = false,
            )
        }
    }
    composable<AcousticProfileRoute> {
        AcousticProfileRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            onCalibrate = { id -> navController.navigate(CalibrationRoute(id)) },
        )
    }
    composable<CalibrationRoute> {
        CalibrationRouteScreen(
            viewModel = hiltViewModel(),
            onDone = { navController.popBackStack() },
        )
    }
    composable<NightSetupRoute> {
        NightSetupRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            onStarted = {
                navController.navigate(NightRoute) {
                    popUpTo<NightSetupRoute> { inclusive = true }
                    launchSingleTop = true
                }
            },
            onOpenProfile = { id -> navController.navigate(AcousticProfileRoute(id)) },
            onCalibrate = { id -> navController.navigate(CalibrationRoute(id)) },
            onOpenNight = { navController.navigateToNight() },
        )
    }
    composable<NightRoute> {
        NightRouteScreen(
            viewModel = hiltViewModel(),
            onOpenSummary = {
                navController.navigate(NightSummaryRoute()) {
                    popUpTo<NightRoute> { inclusive = true }
                    launchSingleTop = true
                }
            },
            onExit = { navController.popBackStack() },
        )
    }
    composable<NightSummaryRoute> {
        NightSummaryRouteScreen(
            viewModel = hiltViewModel(),
            onDone = { navController.popBackStack() },
            onCompare = { navController.navigate(CompareQuestionRoute) { launchSingleTop = true } },
        )
    }
    composable<CompareQuestionRoute> {
        ComparisonRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
        )
    }
    composable<LiminalInsightsRoute> {
        InsightsRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            embeddedInShell = embeddedInShell,
        )
    }
    composable<NightHistoryRoute> {
        NightHistoryRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            onOpenNight = { id -> navController.navigate(NightSummaryRoute(id)) },
        )
    }
}
