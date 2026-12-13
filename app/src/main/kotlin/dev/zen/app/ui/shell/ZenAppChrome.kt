package dev.zen.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import dev.zen.app.R
import dev.zen.app.navigation.HomeRoute
import dev.zen.core.designsystem.component.InstrumentIconSquare
import dev.zen.core.designsystem.component.ZenBinduEmblem
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.navigation.LiminalHomeRoute
import dev.zen.feature.liminal.navigation.LiminalInsightsRoute
import dev.zen.feature.sequences.navigation.SequencesListRoute

enum class ZenTab(
    val route: Any,
    val labelRes: Int,
    val subtitleRes: Int,
    val icon: ImageVector,
) {
    HUB(
        route = HomeRoute,
        labelRes = R.string.tab_hub,
        subtitleRes = R.string.tab_hub_subtitle,
        icon = Icons.Rounded.RadioButtonChecked,
    ),
    SADHANA(
        route = SequencesListRoute,
        labelRes = R.string.tab_sadhana,
        subtitleRes = R.string.tab_sadhana_subtitle,
        icon = Icons.Rounded.AllInclusive,
    ),
    LIMINAL(
        route = LiminalHomeRoute,
        labelRes = R.string.tab_liminal,
        subtitleRes = R.string.tab_liminal_subtitle,
        icon = Icons.Rounded.DarkMode,
    ),
    INSIGHTS(
        route = LiminalInsightsRoute,
        labelRes = R.string.tab_insights,
        subtitleRes = R.string.tab_insights_subtitle,
        icon = Icons.AutoMirrored.Rounded.ShowChart,
    ),
}

fun NavDestination?.toZenTab(): ZenTab? {
    val dest = this ?: return null
    return when {
        dest.hasRoute<HomeRoute>() -> ZenTab.HUB
        dest.hasRoute<SequencesListRoute>() -> ZenTab.SADHANA
        dest.hasRoute<LiminalHomeRoute>() -> ZenTab.LIMINAL
        dest.hasRoute<LiminalInsightsRoute>() -> ZenTab.INSIGHTS
        else -> null
    }
}

@Composable
fun ZenInstrumentTopBar(
    activeTab: ZenTab,
    isNightAmber: Boolean,
    onToggleNightAmber: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenHistory: (() -> Unit)? = null,
    historyTestTag: String = "topbar_history_button",
) {
    val largeFont = isLargeFontScale()
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        Column {
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = ZenDimens.ScreenPadding, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    ZenBinduEmblem(size = 32.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.home_title).uppercase(),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                            )
                            if (!largeFont) {
                                Text(
                                    text = "/ ${stringResource(activeTab.subtitleRes)}",
                                    style = ZenTheme.typographyTokens.labelMono,
                                    color = MaterialTheme.colorScheme.outline,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier =
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Text(
                                text = stringResource(R.string.topbar_offline_badge),
                                style = ZenTheme.typographyTokens.labelStatus,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onOpenHistory != null) {
                        InstrumentIconSquare(
                            icon = Icons.Rounded.History,
                            contentDescription = stringResource(R.string.cd_open_history),
                            onClick = onOpenHistory,
                            size = 44.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag(historyTestTag),
                        )
                    }
                    InstrumentIconSquare(
                        icon = Icons.Rounded.Brightness6,
                        contentDescription = stringResource(R.string.cd_toggle_night_amber),
                        onClick = onToggleNightAmber,
                        size = 44.dp,
                        containerColor =
                        if (isNightAmber) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        contentColor =
                        if (isNightAmber) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        borderColor =
                        if (isNightAmber) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            ZenTheme.colors.cardBorder
                        },
                        modifier = Modifier.testTag("topbar_night_amber_toggle"),
                        stateDescription =
                        stringResource(if (isNightAmber) R.string.cd_night_amber_on else R.string.cd_night_amber_off),
                    )
                    InstrumentIconSquare(
                        icon = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.cd_open_settings),
                        onClick = onOpenSettings,
                        size = 44.dp,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        borderColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("home_settings_button"),
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = ZenTheme.colors.cardBorder.copy(alpha = 0.6f))
        }
    }
}

@Composable
fun ZenBottomBar(
    activeTab: ZenTab,
    onSelectTab: (ZenTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(thickness = 1.dp, color = ZenTheme.colors.cardBorder)
            Row(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ZenTab.entries.forEach { tab ->
                    val isSelected = tab == activeTab
                    val tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    Column(
                        modifier =
                        Modifier
                            .weight(1f)
                            .zenMinTouchTarget()
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) },
                            )
                            .semantics { selected = isSelected }
                            .testTag("nav_tab_${tab.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent),
                        )
                        Spacer(Modifier.height(10.dp))
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(tab.labelRes),
                            style = ZenTheme.typographyTokens.labelMono,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}
