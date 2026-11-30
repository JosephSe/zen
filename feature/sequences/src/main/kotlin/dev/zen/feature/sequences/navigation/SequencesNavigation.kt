package dev.zen.feature.sequences.navigation

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import dev.zen.feature.sequences.domain.SequenceId
import dev.zen.feature.sequences.ui.editor.SequenceEditorRouteScreen
import dev.zen.feature.sequences.ui.list.SequencesListRouteScreen
import kotlinx.serialization.Serializable

@Serializable
data object SequencesListRoute

/** `sequenceId == 0` opens a new in-memory draft. */
@Serializable
data class SequenceEditorRoute(val sequenceId: Long = 0L)

/**
 * Registers the Sequences screens.
 *
 * @param onStartSession called once a sequence is persisted and should start. The session
 *   screen arrives in M4/M5; until then the host decides what to do.
 */
fun NavGraphBuilder.sequencesGraph(
    navController: NavHostController,
    onStartSession: (SequenceId) -> Unit,
) {
    composable<SequencesListRoute> {
        SequencesListRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            onOpenSequence = { id -> navController.navigate(SequenceEditorRoute(id.value)) },
            onNewSequence = { navController.navigate(SequenceEditorRoute()) },
            onStartSequence = onStartSession,
        )
    }
    composable<SequenceEditorRoute> {
        SequenceEditorRouteScreen(
            viewModel = hiltViewModel(),
            onBack = { navController.popBackStack() },
            onStart = onStartSession,
        )
    }
}
