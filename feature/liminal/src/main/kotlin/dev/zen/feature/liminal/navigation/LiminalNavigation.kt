package dev.zen.feature.liminal.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import dev.zen.feature.liminal.ui.calibration.CalibrationRouteScreen
import dev.zen.feature.liminal.ui.home.LiminalHomeRouteScreen
import dev.zen.feature.liminal.ui.profile.AcousticProfileRouteScreen
import kotlinx.serialization.Serializable

@Serializable
data object LiminalHomeRoute

@Serializable
data class AcousticProfileRoute(val profileId: Long)

@Serializable
data class CalibrationRoute(val profileId: Long)

/** Registers the Liminal Lab screens. */
fun NavGraphBuilder.liminalGraph(navController: NavHostController) {
    composable<LiminalHomeRoute> {
        LiminalHomeRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            onOpenProfile = { id -> navController.navigate(AcousticProfileRoute(id)) },
        )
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
}
