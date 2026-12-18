package dev.zen.app.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import dev.zen.app.ui.home.HomeRouteScreen
import dev.zen.app.ui.home.HomeViewModel
import dev.zen.app.ui.sanctum.JournalData
import dev.zen.app.ui.sanctum.JournalRouteScreen
import dev.zen.app.ui.sanctum.journalData
import dev.zen.app.ui.settings.SettingsRouteScreen
import dev.zen.app.ui.settings.SettingsViewModel
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.feature.liminal.navigation.CompareQuestionRoute
import dev.zen.feature.liminal.navigation.LiminalHomeRoute
import dev.zen.feature.liminal.navigation.LiminalInsightsRoute
import dev.zen.feature.liminal.navigation.NightHistoryRoute
import dev.zen.feature.liminal.navigation.NightSetupRoute
import dev.zen.feature.liminal.navigation.NightSummaryRoute
import dev.zen.feature.liminal.navigation.navigateToNight
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.navigation.HistoryRoute
import dev.zen.feature.sequences.navigation.SequenceEditorRoute
import dev.zen.feature.sequences.navigation.navigateToSession
import dev.zen.feature.sequences.ui.list.SequencesListRouteScreen

/**
 * Stable Sanctum navigation host (plan 0004 §2.1, U2.1).
 *
 * Retires the 4-tab bottom bar and persistent top toolbar in favor of Sanctum ([HomeRoute]) with
 * fixed [StudioRoute], [JournalRoute], and quiet [SettingsRoute] (Instrument) doors, while
 * preserving all legacy feature graph routes and active-practice recovery precedence.
 */
@Composable
fun ZenNavHost(
    navController: NavHostController,
    featureEntries: Set<FeatureEntry>,
    modifier: Modifier = Modifier,
    onReturnToActiveSession: (ActivePracticeType) -> Unit = {},
    onOpenWatchSetup: () -> Unit = {},
    onStartSequence: (SequenceId, SadhanaDepth) -> Unit = { _, _ -> },
    onCalibrateProfile: (Long) -> Unit = {},
    onReleaseNightSafeLatch: () -> Unit = {},
    registerFeatureGraphs: NavGraphBuilder.(NavHostController) -> Unit = {},
    homeViewModelProvider: @Composable () -> HomeViewModel = { hiltViewModel() },
    journalDataProvider: @Composable () -> JournalData = { journalData() },
    settingsViewModelProvider: @Composable () -> SettingsViewModel = { hiltViewModel() },
) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier.fillMaxSize(),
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
                    navController.navigate(SettingsRoute) { launchSingleTop = true }
                },
                onStartSequence = onStartSequence,
                onOpenSequenceEditor = { id ->
                    navController.navigate(SequenceEditorRoute(id.value)) { launchSingleTop = true }
                },
                onOpenStudio = {
                    navController.navigate(StudioRoute) { launchSingleTop = true }
                },
                onOpenJournal = {
                    navController.navigate(JournalRoute) { launchSingleTop = true }
                },
                onOpenNightSetup = {
                    navController.navigate(NightSetupRoute) { launchSingleTop = true }
                },
                onOpenNight = {
                    navController.navigateToNight()
                },
                onOpenCalibration = onCalibrateProfile,
                onReleaseNightSafeLatch = onReleaseNightSafeLatch,
                onKeepRecall = { id -> navController.navigate(NightSummaryRoute(id)) },
            )
        }

        composable<StudioRoute> {
            SequencesListRouteScreen(
                viewModel = hiltViewModel(),
                onBack = { navController.popBackStack() },
                onOpenSequence = { id -> navController.navigate(SequenceEditorRoute(id.value)) },
                onNewSequence = { navController.navigate(SequenceEditorRoute()) },
                onStartSequence = onStartSequence,
                onOpenHistory = { navController.navigate(HistoryRoute) },
                onReturnToSession = { navController.navigateToSession() },
                onOpenAcousticProfiles = { navController.navigate(LiminalHomeRoute) },
                embeddedInShell = false,
            )
        }

        composable<JournalRoute> {
            val data = journalDataProvider()
            JournalRouteScreen(
                data = data,
                pendingSitDelete = data.pendingSitDelete,
                pendingNightDelete = data.pendingNightDelete,
                onDeleteSit = data.onDeleteSit,
                onUndoSit = data.onUndoSit,
                onCommitSit = data.onCommitSit,
                onDeleteNight = data.onDeleteNight,
                onUndoNight = data.onUndoNight,
                onCommitNight = data.onCommitNight,
                onOpenNight = { navController.navigate(NightSummaryRoute(it)) },
                onBack = { navController.popBackStack() },
                onOpenSitHistory = { navController.navigate(HistoryRoute) },
                onOpenNightHistory = { navController.navigate(NightHistoryRoute) },
                onOpenInsights = { navController.navigate(LiminalInsightsRoute) },
                onOpenComparison = { navController.navigate(CompareQuestionRoute) { launchSingleTop = true } },
                onOpenSequence = { id -> navController.navigate(SequenceEditorRoute(id.value)) },
            )
        }

        composable<SettingsRoute> {
            val viewModel = settingsViewModelProvider()
            SettingsRouteScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpenWatchSetup = onOpenWatchSetup,
            )
        }

        registerFeatureGraphs(navController)
    }
}
