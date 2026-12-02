package dev.zen.feature.sequences.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import dev.zen.feature.sequences.domain.SadhanaDepth
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.ui.editor.SequenceEditorRouteScreen
import dev.zen.feature.sequences.ui.history.HistoryRouteScreen
import dev.zen.feature.sequences.ui.list.SequencesListRouteScreen
import dev.zen.feature.sequences.ui.session.SessionRouteScreen
import dev.zen.feature.sequences.ui.summary.SessionSummaryRouteScreen
import kotlinx.serialization.Serializable

@Serializable
data object SequencesListRoute

/** `sequenceId == 0` opens a new in-memory draft. */
@Serializable
data class SequenceEditorRoute(val sequenceId: Long = 0L)

/** The one active sit; the screen reads it from `SessionController`, so the route carries nothing. */
@Serializable
data object SessionRoute

@Serializable
data object SessionSummaryRoute

@Serializable
data object HistoryRoute

/** Opens (or returns to) the active session screen without stacking duplicates. */
fun NavController.navigateToSession() {
    navigate(SessionRoute) { launchSingleTop = true }
}

/**
 * Registers the Sequences screens.
 *
 * @param onStartSession asks the host to start a sit at a Sadhana Depth (it owns the
 *   notification-permission prompt) and then to open [SessionRoute] via [navigateToSession].
 */
fun NavGraphBuilder.sequencesGraph(
    navController: NavHostController,
    onStartSession: (SequenceId, SadhanaDepth) -> Unit,
    embeddedInShell: Boolean = false,
) {
    composable<SequencesListRoute> {
        SequencesListRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            onOpenSequence = { id -> navController.navigate(SequenceEditorRoute(id.value)) },
            onNewSequence = { navController.navigate(SequenceEditorRoute()) },
            onStartSequence = onStartSession,
            onOpenHistory = { navController.navigate(HistoryRoute) },
            onReturnToSession = { navController.navigateToSession() },
            embeddedInShell = embeddedInShell,
        )
    }
    composable<SequenceEditorRoute> {
        SequenceEditorRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            onStart = onStartSession,
        )
    }
    composable<SessionRoute> {
        SessionRouteScreen(
            viewModel = hiltViewModel(),
            onFinished = {
                navController.navigate(SessionSummaryRoute) {
                    popUpTo<SessionRoute> { inclusive = true }
                    launchSingleTop = true
                }
            },
            onExit = { navController.popBackStack() },
        )
    }
    composable<SessionSummaryRoute> {
        SessionSummaryRouteScreen(
            viewModel = hiltViewModel(),
            onDone = { navController.popBackStack() },
            onRepeat = { id, depth ->
                navController.popBackStack()
                onStartSession(id, depth)
            },
        )
    }
    composable<HistoryRoute> {
        HistoryRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
        )
    }
}
