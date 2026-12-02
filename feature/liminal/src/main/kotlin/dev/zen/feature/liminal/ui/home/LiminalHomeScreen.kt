package dev.zen.feature.liminal.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.audio.BellCatalog
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.ui.formatDb

@Composable
fun LiminalHomeRouteScreen(
    viewModel: LiminalHomeViewModel,
    onBack: () -> Unit,
    onOpenProfile: (Long) -> Unit,
    onPlanNight: () -> Unit,
    onOpenNight: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenInsights: () -> Unit = {},
    onCalibrate: (Long) -> Unit = {},
    embeddedInShell: Boolean = false,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val newName = stringResource(R.string.liminal_new_profile_name)
    LiminalHomeScreen(
        state = state,
        onBack = onBack,
        onOpenProfile = onOpenProfile,
        onNewProfile = { viewModel.createProfile(newName, onOpenProfile) },
        onPlanNight = onPlanNight,
        onOpenNight = onOpenNight,
        onOpenHistory = onOpenHistory,
        onOpenInsights = onOpenInsights,
        embeddedInShell = embeddedInShell,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiminalHomeScreen(
    state: LiminalHomeUiState,
    onBack: () -> Unit,
    onOpenProfile: (Long) -> Unit,
    onNewProfile: () -> Unit,
    modifier: Modifier = Modifier,
    onPlanNight: () -> Unit = {},
    onOpenNight: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenInsights: () -> Unit = {},
    embeddedInShell: Boolean = false,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (!embeddedInShell) {
                TopAppBar(
                    title = { Text(stringResource(R.string.liminal_feature_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.zenMinTouchTarget()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewProfile,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.liminal_new_profile)) },
                modifier = Modifier.testTag("liminal_new_profile"),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag("liminal_home_list"),
            contentPadding = PaddingValues(start = ZenDimens.ScreenPadding, end = ZenDimens.ScreenPadding, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(ZenDimens.CardSpacing),
        ) {
            item(key = "intro") {
                Text(
                    text = stringResource(R.string.liminal_home_intro),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "nights") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.nightRunning) {
                        Button(
                            onClick = onOpenNight,
                            modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("liminal_return_night"),
                        ) { Text(stringResource(R.string.liminal_return_night)) }
                    } else {
                        Button(
                            onClick = onPlanNight,
                            enabled = state.profiles.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("liminal_plan_night"),
                        ) { Text(stringResource(R.string.liminal_plan_night)) }
                    }
                    OutlinedButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("liminal_history"),
                    ) { Text(stringResource(R.string.night_history_title)) }
                    OutlinedButton(
                        onClick = onOpenInsights,
                        modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("liminal_insights"),
                    ) { Text(stringResource(R.string.liminal_insights)) }
                }
            }
            item(key = "heading") {
                Text(
                    text = stringResource(R.string.liminal_profiles_heading),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(items = state.profiles, key = { it.id }) { profile ->
                ProfileCard(profile = profile, onClick = { onOpenProfile(profile.id) })
            }
        }
    }
}

@Composable
private fun ProfileCard(profile: AcousticProfile, onClick: () -> Unit) {
    InstrumentCard(
        onClick = onClick,
        modifier = Modifier.testTag("liminal_profile_${profile.id}"),
    ) {
        Text(text = profile.name, style = MaterialTheme.typography.titleMedium)
        Text(
            text =
            stringResource(
                R.string.liminal_profile_summary,
                BellCatalog.displayName(profile.totemSoundId),
                formatDb(profile.whisperFloorDb),
                formatDb(profile.cueLevelDb),
            ),
            style = ZenTheme.typographyTokens.labelMono,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
