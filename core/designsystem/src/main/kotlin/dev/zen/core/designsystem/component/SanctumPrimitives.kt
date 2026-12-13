package dev.zen.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zen.core.common.LightPolicy
import dev.zen.core.designsystem.theme.NightSafeBackground
import dev.zen.core.designsystem.theme.NightSafeHairline
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget

enum class AxisOrientation {
    HORIZONTAL,
    VERTICAL,
}

/**
 * Quiet sentence-case screen header (plan 0004 §2.1, §3.1, §6.1, U1.3).
 *
 * Avoids filled configuration tiles that visually compete with practice, respects policy-aware touch
 * target minimums (48 dp Day / 56 dp Night-safe), and stacks cleanly at 200% font scale.
 */
@Composable
fun QuietHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onNavigateBack: (() -> Unit)? = null,
    backContentDescription: String? = null,
    backTestTag: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    actionTestTag: String? = null,
) {
    val spacing = ZenTheme.spacing
    val minTarget = spacing.minControlHeight
    val largeFont = isLargeFontScale()

    val backControl: (@Composable () -> Unit)? =
        if (onNavigateBack != null) {
            {
                Box(
                    modifier =
                    Modifier
                        .zenMinTouchTarget(minTarget)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onNavigateBack)
                        .then(if (backTestTag != null) Modifier.testTag(backTestTag) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = backContentDescription,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        } else {
            null
        }

    val actionControl: (@Composable () -> Unit)? =
        if (!actionLabel.isNullOrBlank() && onActionClick != null) {
            {
                Box(
                    modifier =
                    Modifier
                        .defaultMinSize(minWidth = minTarget, minHeight = minTarget)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onActionClick)
                        .then(if (actionTestTag != null) Modifier.testTag(actionTestTag) else Modifier)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = actionLabel,
                        style = ZenTheme.typographyTokens.instrumentLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            null
        }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = spacing.pageGutter, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (largeFont && actionControl != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    backControl?.invoke()
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            style = ZenTheme.typographyTokens.sanctumTitle,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = ZenTheme.typographyTokens.secondaryReadable,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    actionControl()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        backControl?.invoke()
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = title,
                                style = ZenTheme.typographyTokens.sanctumTitle,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { heading() },
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = ZenTheme.typographyTokens.secondaryReadable,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (actionControl != null) {
                        Spacer(Modifier.width(8.dp))
                        actionControl()
                    }
                }
            }
        }
    }
}

/**
 * Calm sentence-case primary action button (plan 0004 §3.1, §6.1, U1.3).
 *
 * Enforces policy-aware target geometry (56 dp Day / 64 dp Night-safe by default), closed Night-safe
 * disabled tokens without alpha blue/grey leaks, and graceful wrapping at 200% font scale.
 */
@Composable
fun PrimaryAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    minHeight: Dp = ZenTheme.spacing.primaryControlHeight,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val isNightPolicy = ZenTheme.lightPolicy != LightPolicy.DAY || ZenTheme.colors.isNightAmber
    val disabledContainer =
        if (isNightPolicy) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            containerColor.copy(alpha = 0.3f)
        }
    val disabledContent =
        if (isNightPolicy) {
            MaterialTheme.colorScheme.outline
        } else {
            contentColor.copy(alpha = 0.55f)
        }

    Button(
        onClick = onClick,
        enabled = enabled,
        modifier =
        modifier.defaultMinSize(
            minWidth = ZenTheme.spacing.minControlHeight,
            minHeight = minHeight,
        ),
        shape = RoundedCornerShape(10.dp),
        border = if (!enabled && isNightPolicy) BorderStroke(1.dp, NightSafeHairline) else null,
        colors =
        ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = disabledContainer,
            disabledContentColor = disabledContent,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Decorative 1-physical-pixel axis rule (plan 0004 §3.1, U1.3).
 *
 * Renders an exact `1 px` stroke (`1f / density` dp) and clears semantics so a dim hairline is never
 * treated as the sole focus or accessible boundary indicator.
 */
@Composable
fun InstrumentAxis(
    modifier: Modifier = Modifier,
    orientation: AxisOrientation = AxisOrientation.HORIZONTAL,
    color: Color = ZenTheme.colors.hairline,
) {
    val onePixelDp = with(LocalDensity.current) { (1f / density).dp }
    val sizeModifier =
        when (orientation) {
            AxisOrientation.HORIZONTAL -> modifier.fillMaxWidth().height(onePixelDp)
            AxisOrientation.VERTICAL -> modifier.fillMaxHeight().width(onePixelDp)
        }
    Canvas(modifier = sizeModifier.clearAndSetSemantics {}) {
        when (orientation) {
            AxisOrientation.HORIZONTAL ->
                drawLine(
                    color = color,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1f,
                )

            AxisOrientation.VERTICAL ->
                drawLine(
                    color = color,
                    start = Offset(size.width / 2f, 0f),
                    end = Offset(size.width / 2f, size.height),
                    strokeWidth = 1f,
                )
        }
    }
}

/**
 * Closed-palette bottom sheet (plan 0004 §3.1, §6.3, U1.3).
 *
 * Preserves [ZenModalBottomSheet]'s status-bar inset stability while removing Material3 tonal tint,
 * white/grey drag handles, and non-black scrims on Night-safe routes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NightSafeSheet(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    dismissLabel: String? = null,
    dismissTestTag: String = "night_safe_sheet_dismiss",
    content: @Composable ColumnScope.() -> Unit,
) {
    val isNightPolicy = ZenTheme.lightPolicy != LightPolicy.DAY || ZenTheme.colors.isNightAmber
    val containerColor = if (isNightPolicy) NightSafeBackground else MaterialTheme.colorScheme.surfaceContainerLow
    val scrimColor = if (isNightPolicy) Color.Black.copy(alpha = 0.90f) else Color.Black.copy(alpha = 0.65f)
    val spacing = ZenTheme.spacing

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
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.pageGutter)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = ZenTheme.typographyTokens.sanctumTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (!dismissLabel.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier =
                        Modifier
                            .defaultMinSize(
                                minWidth = spacing.minControlHeight,
                                minHeight = spacing.minControlHeight,
                            ).clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onDismissRequest)
                            .testTag(dismissTestTag)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = dismissLabel,
                            style = ZenTheme.typographyTokens.instrumentLabel,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            InstrumentAxis()
            content()
        }
    }
}
