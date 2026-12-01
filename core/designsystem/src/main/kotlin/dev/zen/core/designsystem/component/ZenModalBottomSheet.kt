package dev.zen.core.designsystem.component

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A full-height-capable [ModalBottomSheet] that stays still while dragged.
 *
 * Material3 pads sheet content with the status-bar inset *minus the sheet's current offset*, so the
 * sheet's height changes as it moves. Its resting (Expanded) anchor is computed from that height, so
 * a sheet about one screen tall re-anchors on every frame of a drag near the top and jumps up and
 * down. Here the status bar is kept outside the sheet and only the bottom inset reaches the content,
 * so the height no longer depends on the offset.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZenModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        content = content,
    )
}
