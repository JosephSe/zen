package dev.zen.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.zen.core.common.LightPolicy
import dev.zen.core.designsystem.theme.NightSafeBackground
import dev.zen.core.designsystem.theme.NightSafeHairline
import dev.zen.core.designsystem.theme.ZenTheme

/**
 * A full-height-capable [ModalBottomSheet] that stays still while dragged and honors closed Night-safe
 * surfaces (plan 0004 U1.2).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZenModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    val isNightPolicy = ZenTheme.lightPolicy != LightPolicy.DAY || ZenTheme.colors.isNightAmber
    val containerColor = if (isNightPolicy) NightSafeBackground else MaterialTheme.colorScheme.surfaceContainerLow
    val scrimColor = if (isNightPolicy) Color.Black.copy(alpha = 0.90f) else Color.Black.copy(alpha = 0.65f)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        sheetState = sheetState,
        containerColor = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        scrimColor = scrimColor,
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (isNightPolicy) {
                    InstrumentAxis(color = NightSafeHairline)
                }
                Box(
                    modifier =
                    Modifier
                        .padding(vertical = 12.dp)
                        .size(width = 36.dp, height = 3.dp)
                        .clip(CircleShape)
                        .background(ZenTheme.colors.hairline),
                )
            }
        },
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        content = content,
    )
}
