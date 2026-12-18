package dev.zen.feature.liminal.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeHeader
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.isLargeFontScale
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.ZenTheme
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.domain.OutcomeRates
import dev.zen.feature.liminal.domain.PracticeInsights
import dev.zen.feature.liminal.domain.RemHitRate
import dev.zen.feature.liminal.domain.RemWindowAdvisor
import dev.zen.feature.liminal.domain.SweetSpots
import dev.zen.feature.liminal.ui.components.HypnogramChart
import dev.zen.feature.liminal.ui.formatDb
import dev.zen.feature.liminal.ui.openHealthConnectSettings
import dev.zen.feature.liminal.ui.rememberHealthPermissionRequest
import kotlin.math.roundToInt

@Composable
fun InsightsRouteScreen(
    viewModel: InsightsViewModel,
    onBack: () -> Unit,
    embeddedInShell: Boolean = false,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshHealth() }
    val requestHealth = rememberHealthPermissionRequest(viewModel::onHealthPermissionResult)
    InsightsScreen(
        state = state,
        onBack = onBack,
        onSyncWearable = requestHealth,
        onOpenHealthConnect = { openHealthConnectSettings(context) },
        onTuneGate = viewModel::tuneGate,
        onResetGate = viewModel::resetGate,
        embeddedInShell = embeddedInShell,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(
    state: InsightsUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSyncWearable: () -> Unit = {},
    onOpenHealthConnect: () -> Unit = {},
    onTuneGate: () -> Unit = {},
    onResetGate: () -> Unit = {},
    embeddedInShell: Boolean = false,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (!embeddedInShell) {
                PracticeHeader(
                    title = stringResource(R.string.insights_title),
                    backLabel = stringResource(R.string.cd_back),
                    onBack = onBack,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ZenDimens.ScreenPadding, vertical = 14.dp)
                .testTag("insights_list"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            state.comparison?.takeIf { state.nights > 0 }?.let { report ->
                Text(stringResource(R.string.recall_comparison), style = PracticeHeading)
                RecallFractions(report)
            }
            val practice = state.practice
            if (!state.loading && state.nights == 0) {
                Text(
                    text = stringResource(R.string.insights_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("insights_empty"),
                )
            } else if (practice != null) {
                PracticeCard(practice)
                SweetSpotCard(practice)
            }

            RemCard(state, onSyncWearable, onOpenHealthConnect, onTuneGate, onResetGate)

            HorizontalDivider()
            Text(stringResource(R.string.insights_local), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PracticeCard(practice: PracticeInsights) {
    Column(Modifier.fillMaxWidth().testTag("insights_practice"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider()
        Text(stringResource(R.string.insights_practice_title), style = PracticeHeading)
        val minutes = practice.obeMedianSitMinutes
        if (minutes != null) {
            val breaths = practice.obeMedianBreaths
            Text(
                text = if (breaths != null) {
                    stringResource(R.string.insights_obe_sits_breaths, minutes, breaths)
                } else {
                    stringResource(R.string.insights_obe_sits, minutes)
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("insights_obe_median"),
            )
        }

        Text(
            text = stringResource(R.string.insights_practice_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val with = practice.withSadhana
        val without = practice.withoutSadhana
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CompareRow("", stringResource(R.string.insights_with_sit), stringResource(R.string.insights_without_sit), header = true)
            HorizontalDivider(thickness = 1.dp, color = ZenTheme.colors.cardBorder.copy(alpha = 0.6f))
            CompareRow(stringResource(R.string.insights_row_nights), with.nights.toString(), without.nights.toString())
            RateRow(stringResource(R.string.insights_row_breakthrough), with, without) { it.breakthrough }
            RateRow(stringResource(R.string.tag_obe_exit), with, without) { it.obeExit }
            RateRow(stringResource(R.string.tag_vibrations), with, without) { it.vibrations }
            RateRow(stringResource(R.string.tag_lucid_dream), with, without) { it.lucid }
            RateRow(stringResource(R.string.insights_row_bookmarked), with, without) { it.bookmarkedNights }
        }
    }
}

@Composable
private fun RateRow(label: String, with: OutcomeRates, without: OutcomeRates, count: (OutcomeRates) -> Int) {
    CompareRow(label, rateText(with, count(with)), rateText(without, count(without)))
}

@Composable
private fun rateText(group: OutcomeRates, count: Int): String {
    val pct = group.rate(count) ?: return stringResource(R.string.insights_none)
    return stringResource(R.string.insights_rate, pct.roundToInt(), count)
}

@Composable
private fun CompareRow(label: String, with: String, without: String, header: Boolean = false) {
    if (isLargeFontScale()) {
        if (!header) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.insights_with_sit) + " · " + with)
            Text(stringResource(R.string.insights_without_sit) + " · " + without)
            HorizontalDivider()
        }
        return
    }
    val labelStyle = MaterialTheme.typography.bodyMedium
    val valStyle = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = labelStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1.3f),
        )
        Text(
            text = with,
            style = valStyle,
            color = if (header) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = without,
            style = valStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SweetSpotCard(practice: PracticeInsights) {
    Column(Modifier.testTag("insights_sweet_spot"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        Text(stringResource(R.string.insights_sweet_title), style = PracticeHeading)
        val offset = practice.sweetSpotOffsetMs
        val level = practice.sweetSpotLevelDb
        Text(
            text =
            if (offset != null && level != null) {
                stringResource(R.string.insights_sweet_body, offsetText(offset), formatDb(level), practice.sweetSpots)
            } else {
                stringResource(R.string.insights_sweet_none)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun RemCard(
    state: InsightsUiState,
    onSyncWearable: () -> Unit,
    onOpenHealthConnect: () -> Unit,
    onTuneGate: () -> Unit,
    onResetGate: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("insights_rem"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider()
        Text(stringResource(R.string.insights_hypnogram_title), style = PracticeHeading)
        val syncedNight = state.rem?.latestSyncedNight
        val chartNight = syncedNight ?: state.latestNight
        val chartStages = if (syncedNight != null) state.rem.latestSyncedStages else emptyList()
        val chartSpots =
            remember(chartNight, state.latestNight, state.latestSweetSpots) {
                if (chartNight === state.latestNight) {
                    state.latestSweetSpots
                } else {
                    chartNight?.let { SweetSpots.find(it.events) }.orEmpty()
                }
            }
        if (chartNight != null && (chartStages.isNotEmpty() || chartNight.events.isNotEmpty())) {
            HypnogramChart(
                record = chartNight,
                spots = chartSpots,
                stages = chartStages,
                canvasTestTag = "insights_hypnogram_canvas",
            )
        }

        GateLine(state, onResetGate)
        val body = MaterialTheme.typography.bodyMedium
        when (state.health) {
            HealthAccess.UNAVAILABLE -> Text(stringResource(R.string.health_unavailable), style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)

            HealthAccess.NOT_GRANTED -> {
                Text(stringResource(R.string.health_explain), style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PracticeButton(
                    label = stringResource(R.string.health_sync),
                    onClick = onSyncWearable,
                    modifier = Modifier.fillMaxWidth().testTag("insights_health_sync"),
                )
                if (state.healthDenied) HealthDenied(onOpenHealthConnect, "insights_health_settings")
            }

            HealthAccess.GRANTED -> {
                val rem = state.rem
                if (rem == null) {
                    Text(stringResource(R.string.health_reading), style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    RecessedWell(contentPadding = PaddingValues(12.dp)) {
                        Text(
                            text = stringResource(R.string.insights_rem_synced, rem.syncedNights),
                            style = ZenTheme.typographyTokens.labelMono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("insights_rem_synced"),
                        )
                        Text(
                            text = hitRateText(rem.hitRate),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("insights_rem_hit_rate"),
                        )
                    }
                    GateAdviceBlock(state, rem, onTuneGate)
                }
            }
        }
    }
}

@Composable
private fun GateAdviceBlock(state: InsightsUiState, rem: RemOverview, onTuneGate: () -> Unit) {
    val advice = rem.advice
    val minutes = state.adviceGateMinutes
    if (advice == null || minutes == null) {
        Text(
            text = stringResource(R.string.insights_gate_needs_nights, RemWindowAdvisor.MIN_NIGHTS),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.insights_rem_title), style = PracticeHeading)
        Text(
            text = stringResource(R.string.insights_rem_onset, offsetText(advice.medianOnsetMs), advice.nights),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("insights_rem_onset"),
        )
        val sources = rem.sleepSources
        Text(
            text =
            if (sources.isEmpty()) {
                stringResource(R.string.insights_gate_source_unlabeled)
            } else {
                stringResource(R.string.insights_gate_source, sources.joinToString())
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("insights_gate_source"),
        )
        if (state.nightArmed) {
            Text(
                text = stringResource(R.string.insights_gate_armed),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("insights_gate_armed"),
            )
        }
        PracticeButton(
            label =
            if (state.adviceApplied) {
                stringResource(R.string.insights_gate_applied)
            } else {
                stringResource(R.string.insights_tune_gate, minutes / 60, minutes % 60)
            },
            onClick = onTuneGate,
            enabled = !state.adviceApplied && !state.nightArmed,
            modifier = Modifier.fillMaxWidth().testTag("insights_tune_gate"),
        )
    }
}

@Composable
private fun GateLine(state: InsightsUiState, onResetGate: () -> Unit) {
    val tuned = state.tunedGateMinutes
    val shown = if (tuned > 0) tuned else state.defaultGateMinutes
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text =
            stringResource(
                if (tuned > 0) R.string.insights_gate_current_tuned else R.string.insights_gate_current_default,
                shown / 60,
                shown % 60,
            ),
            style = ZenTheme.typographyTokens.labelMono,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).testTag("insights_gate_current"),
        )
        if (tuned > 0) {
            TextButton(onClick = onResetGate, modifier = Modifier.zenMinTouchTarget().testTag("insights_reset_gate")) {
                Text(stringResource(R.string.insights_gate_reset))
            }
        }
    }
}

/** Shown after a refused request; Android does not ask twice, so Health Connect is where to allow it. */
@Composable
internal fun HealthDenied(onOpenHealthConnect: () -> Unit, tag: String) {
    Text(
        text = stringResource(R.string.health_denied),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
    OutlinedButton(onOpenHealthConnect, Modifier.fillMaxWidth().testTag(tag)) {
        Text(stringResource(R.string.health_open_settings))
    }
}

@Composable
internal fun hitRateText(rate: RemHitRate): String {
    val pct = rate.pct ?: return stringResource(R.string.health_hit_rate_none)
    return stringResource(R.string.health_hit_rate, pct.roundToInt(), rate.hits, rate.cues)
}

@Composable
internal fun offsetText(ms: Long): String {
    val minutes = (ms / 60_000L).toInt()
    return stringResource(R.string.insights_offset, minutes / 60, minutes % 60)
}
