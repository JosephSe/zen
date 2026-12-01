package dev.zen.core.designsystem.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.R

/**
 * A list row that can be deleted by swiping it left, from a long-press menu, or with a TalkBack
 * custom action. [onClick], when given, opens the row; [contentModifier] goes on the clickable row
 * itself (for a test tag). Pair it with [DeletedRecordSnackbar] so the
 * delete can be undone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeletableRow(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentModifier: Modifier = Modifier,
    shape: Shape = CardDefaults.shape,
    content: @Composable () -> Unit,
) {
    val deleteLabel = stringResource(R.string.deletable_row_delete)
    val currentOnDelete by rememberUpdatedState(onDelete)
    var menuOpen by remember { mutableStateOf(false) }
    val swipe = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = swipe,
        enableDismissFromStartToEnd = false,
        onDismiss = { currentOnDelete() },
        backgroundContent = {
            Box(
                modifier =
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
        modifier =
        modifier.semantics {
            customActions =
                listOf(
                    CustomAccessibilityAction(deleteLabel) {
                        currentOnDelete()
                        true
                    },
                )
        },
    ) {
        val gestures =
            if (onClick != null) {
                Modifier.combinedClickable(onClick = onClick, onLongClick = { menuOpen = true }, onLongClickLabel = deleteLabel)
            } else {
                // Not clickable for TalkBack, which deletes through the custom action instead.
                Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { menuOpen = true }) }
            }
        Box(contentModifier.clip(shape).then(gestures)) {
            content()
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(deleteLabel) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        currentOnDelete()
                    },
                    modifier = Modifier.testTag("deletable_row_menu_delete"),
                )
            }
        }
    }
}

/**
 * Shows "Deleted · [name]" with Undo while [key] is non-null. A new [key] replaces the snackbar.
 * [onUndo] runs on Undo; [onTimeout] when the snackbar is dismissed or times out.
 */
@Composable
fun DeletedRecordSnackbar(
    key: Long?,
    name: String,
    hostState: SnackbarHostState,
    onUndo: () -> Unit,
    onTimeout: () -> Unit,
) {
    val message = stringResource(R.string.deleted_record, name)
    val undo = stringResource(R.string.deleted_record_undo)
    val currentOnUndo by rememberUpdatedState(onUndo)
    val currentOnTimeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(key) {
        if (key == null) return@LaunchedEffect
        val result = hostState.showSnackbar(message = message, actionLabel = undo, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) currentOnUndo() else currentOnTimeout()
    }
}
