package dev.zen.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.app.R
import dev.zen.core.common.ActivePracticeType
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.zenMinTouchTarget

@Composable
fun HomeRouteScreen(
    viewModel: HomeViewModel,
    featureEntries: Set<FeatureEntry>,
    onFeatureClick: (FeatureEntry) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sortedEntries = featureEntries.sortedBy { it.order }

    HomeScreen(
        featureEntries = sortedEntries,
        activePractice = uiState.activePractice,
        onFeatureClick = onFeatureClick,
        onReturnToActiveSession = onReturnToActiveSession,
        onOpenSettings = onOpenSettings,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    featureEntries: List<FeatureEntry>,
    activePractice: ActivePracticeType,
    onFeatureClick: (FeatureEntry) -> Unit,
    onReturnToActiveSession: (ActivePracticeType) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sortedEntries = remember(featureEntries) { featureEntries.sortedBy { it.order } }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.home_title),
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Text(
                            text = stringResource(R.string.home_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier =
                        Modifier
                            .zenMinTouchTarget()
                            .testTag("home_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.cd_open_settings),
                        )
                    }
                },
                colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding =
            PaddingValues(
                horizontal = ZenDimens.ScreenPadding,
                vertical = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ZenDimens.CardSpacing),
        ) {
            if (activePractice != ActivePracticeType.NONE) {
                item(key = "active_banner") {
                    ActivePracticeBanner(
                        activePractice = activePractice,
                        onClick = { onReturnToActiveSession(activePractice) },
                    )
                }
            }

            if (sortedEntries.isEmpty()) {
                item(key = "empty_hub") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.home_empty_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = stringResource(R.string.home_empty_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            FilledTonalButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.zenMinTouchTarget(),
                            ) {
                                Text(text = stringResource(R.string.home_open_settings))
                            }
                        }
                    }
                }
            } else {
                items(
                    items = sortedEntries,
                    key = { entry -> entry.id },
                ) { entry ->
                    FeatureEntryCard(
                        entry = entry,
                        onClick = { onFeatureClick(entry) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivePracticeBanner(
    activePractice: ActivePracticeType,
    onClick: () -> Unit,
) {
    val labelRes =
        when (activePractice) {
            ActivePracticeType.SEQUENCE -> R.string.home_active_banner_sequence
            ActivePracticeType.LIMINAL -> R.string.home_active_banner_liminal
            ActivePracticeType.NONE -> R.string.home_active_banner_sequence
        }
    Card(
        onClick = onClick,
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
            .testTag("active_practice_banner"),
        colors =
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun FeatureEntryCard(
    entry: FeatureEntry,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier =
        Modifier
            .fillMaxWidth()
            .zenMinTouchTarget()
            .testTag("feature_card_${entry.id}"),
        colors =
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(entry.titleRes),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(entry.subtitleRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
