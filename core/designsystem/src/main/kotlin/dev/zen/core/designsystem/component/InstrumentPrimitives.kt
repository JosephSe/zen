package dev.zen.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import androidx.compose.ui.semantics.stateDescription as semanticsStateDescription

/**
 * Flat tonal instrument card with a discrete 1dp hairline border and zero drop shadow.
 */
@Composable
fun InstrumentCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = ZenTheme.colors.cardBorder,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

/**
 * Tier-1 recessed well for telemetry readouts, acoustic specs, and nested segmented controls.
 */
@Composable
fun RecessedWell(
    modifier: Modifier = Modifier,
    containerColor: Color = ZenTheme.colors.recessedWell,
    borderColor: Color = ZenTheme.colors.cardBorder.copy(alpha = 0.65f),
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

/**
 * Compact uppercase monospace status pill (e.g., "45 MIN", "TLR ACTIVE", "PAIRED", "C3 · 130.8Hz").
 */
@Composable
fun StatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    dotColor: Color? = null,
    borderColor: Color? = null,
) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier =
        modifier
            .clip(shape)
            .background(containerColor)
            .then(if (borderColor != null) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (dotColor != null) {
            Box(
                modifier =
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Text(
            text = text,
            style = ZenTheme.typographyTokens.labelMono,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Monospace section eyebrow row: uppercase left label with optional leading dot, right metadata.
 */
@Composable
fun SectionEyebrow(
    label: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    dotColor: Color? = null,
    labelColor: Color = MaterialTheme.colorScheme.outline,
    trailingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (dotColor != null) {
                Box(
                    modifier =
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Text(
                text = label.uppercase(),
                style = ZenTheme.typographyTokens.labelStatus,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!trailing.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailing.uppercase(),
                style = ZenTheme.typographyTokens.labelMono,
                color = trailingColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Tactile recessed segmented selector supporting 1- or 2-line labels (e.g. Short/Daily/Deep or TLR/WBTB).
 * Stacks vertically at [LARGE_FONT_SCALE] so labels never clip at 200% font size.
 */
@Composable
fun <T> SegmentedInstrumentBar(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    subtitle: (@Composable (T) -> String?)? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    optionModifier: (T) -> Modifier = { Modifier },
) {
    val containerShape = RoundedCornerShape(8.dp)
    val itemShape = RoundedCornerShape(6.dp)
    val largeFont = isLargeFontScale()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = containerShape,
        color = ZenTheme.colors.recessedWell,
        border = BorderStroke(1.dp, ZenTheme.colors.cardBorder.copy(alpha = 0.65f)),
    ) {
        if (largeFont) {
            Column(
                modifier = Modifier.padding(4.dp).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                options.forEach { option ->
                    val isSelected = option == selected
                    SegmentedOptionCell(
                        title = label(option),
                        subtitle = subtitle?.invoke(option),
                        selected = isSelected,
                        accentColor = accentColor,
                        shape = itemShape,
                        onClick = { onSelect(option) },
                        modifier = Modifier.fillMaxWidth().then(optionModifier(option)),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(4.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                options.forEach { option ->
                    val isSelected = option == selected
                    SegmentedOptionCell(
                        title = label(option),
                        subtitle = subtitle?.invoke(option),
                        selected = isSelected,
                        accentColor = accentColor,
                        shape = itemShape,
                        onClick = { onSelect(option) },
                        modifier = Modifier.weight(1f).then(optionModifier(option)),
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentedOptionCell(
    title: String,
    subtitle: String?,
    selected: Boolean,
    accentColor: Color,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent
    val border = if (selected) accentColor.copy(alpha = 0.45f) else Color.Transparent
    val titleColor = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
    val subtitleColor = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline

    Column(
        modifier =
        modifier
            .zenMinTouchTarget()
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = ZenTheme.typographyTokens.labelMono,
            color = titleColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = ZenTheme.typographyTokens.labelStatus,
                color = subtitleColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Primary Instrument Key: solid Solar Amber fill, dark onPrimary monospace text, min height 52dp.
 */
@Composable
fun InstrumentPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.zenMinTouchTarget(),
        shape = RoundedCornerShape(8.dp),
        colors =
        ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.3f),
            disabledContentColor = contentColor.copy(alpha = 0.5f),
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = ZenTheme.typographyTokens.labelMono,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Secondary Liminal Indigo Key: Celestial Indigo container with luminous label text, min height 52dp.
 */
@Composable
fun InstrumentSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    InstrumentPrimaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        icon = icon,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )
}

/**
 * Ghost / Minimalist Tap Region: transparent fill, 1dp hairline border, clean monospace text.
 */
@Composable
fun InstrumentGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    borderColor: Color = ZenTheme.colors.cardBorder,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.zenMinTouchTarget(),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (enabled) borderColor else borderColor.copy(alpha = 0.4f)),
        colors =
        ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = contentColor,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text.uppercase(),
            style = ZenTheme.typographyTokens.labelMono,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 52×52dp machined square icon button (e.g., Tune button next to Start CTA, or top-bar action).
 */
@Composable
fun InstrumentIconSquare(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    borderColor: Color = ZenTheme.colors.cardBorder,
    stateDescription: String? = null,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier =
        modifier
            .size(size)
            .zenMinTouchTarget()
            .clip(shape)
            .background(containerColor)
            .border(1.dp, borderColor, shape)
            .then(
                if (stateDescription != null) {
                    Modifier.semantics { this.semanticsStateDescription = stateDescription }
                } else {
                    Modifier
                },
            ).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Recessed numeric well with tactile - / + stepper squares for one-handed tuning.
 */
@Composable
fun InstrumentStepper(
    label: String,
    valueText: String,
    unitText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decrementDescription: String,
    incrementDescription: String,
    modifier: Modifier = Modifier,
    canDecrement: Boolean = true,
    canIncrement: Boolean = true,
) {
    RecessedWell(
        modifier = modifier,
        contentPadding = PaddingValues(10.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = ZenTheme.typographyTokens.labelStatus,
            color = MaterialTheme.colorScheme.outline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val readout: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = valueText,
                    style = ZenTheme.typographyTokens.cadenceMetric,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (unitText.isNotBlank()) {
                    Text(
                        text = unitText,
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
            }
        }
        val buttons: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StepperButton(
                    icon = Icons.Rounded.Remove,
                    contentDescription = decrementDescription,
                    enabled = canDecrement,
                    onClick = onDecrement,
                )
                StepperButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = incrementDescription,
                    enabled = canIncrement,
                    onClick = onIncrement,
                )
            }
        }
        if (isLargeFontScale()) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                readout()
                buttons()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                readout()
                buttons()
            }
        }
    }
}

@Composable
private fun StepperButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier.zenMinTouchTarget().clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
            Modifier
                .size(36.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 1f else 0.4f))
                .border(1.dp, ZenTheme.colors.cardBorder, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.35f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Horizontal thin progress rail with machined rounded caps for stage proportions & active session progress.
 */
@Composable
fun InstrumentProgressRail(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    height: Dp = 4.dp,
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier =
        modifier
            .clearAndSetSemantics {}
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(trackColor),
    ) {
        if (clamped > 0f) {
            Box(
                modifier =
                Modifier
                    .fillMaxWidth(clamped)
                    .height(height)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/**
 * Utility row with monospace key/value telemetry pair.
 */
@Composable
fun TelemetryRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    leadingValue: (@Composable RowScope.() -> Unit)? = null,
) {
    val reading: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            leadingValue?.invoke(this)
            Text(
                text = value,
                style = ZenTheme.typographyTokens.labelMono,
                color = valueColor,
            )
        }
    }
    val caption: @Composable (Modifier) -> Unit = { layout ->
        Text(label, layout, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (isLargeFontScale()) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            caption(Modifier)
            reading()
        }
    } else {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            caption(Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            reading()
        }
    }
}
