package dev.zen.feature.liminal.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import dev.zen.core.designsystem.theme.ZenDimens
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.domain.OutcomeRates
import dev.zen.feature.liminal.domain.PracticeInsights
import dev.zen.feature.liminal.domain.RemHitRate
import dev.zen.feature.liminal.domain.RemWindowAdvisor
import dev.zen.feature.liminal.ui.formatDb
import dev.zen.feature.liminal.ui.openHealthConnectSettings
import dev.zen.feature.liminal.ui.rememberHealthPermissionRequest
import kotlin.math.roundToInt

@Composable
fun InsightsRouteScreen(
    viewModel: InsightsViewModel,
    onBack: () -> Unit,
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
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.insights_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.zenMinTouchTarget()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ZenDimens.ScreenPadding, vertical = 16.dp)
                .testTag("insights_list"),
            verticalArrangement = Arrangement.spacedBy(ZenDimens.CardSpacing),
        ) {
            Text(
                text = stringResource(R.string.insights_private),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
        }
    }
}

@Composable
private fun InsightCard(title: String, tag: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag(tag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun PracticeCard(practice: PracticeInsights) {
    InsightCard(stringResource(R.string.insights_practice_title), "insights_practice") {
        Text(
            text = stringResource(R.string.insights_practice_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val with = practice.withSadhana
        val without = practice.withoutSadhana
        CompareRow("", stringResource(R.string.insights_with_sit), stringResource(R.string.insights_without_sit), header = true)
        CompareRow(stringResource(R.string.insights_row_nights), with.nights.toString(), without.nights.toString())
        RateRow(stringResource(R.string.insights_row_breakthrough), with, without) { it.breakthrough }
        RateRow(stringResource(R.string.tag_obe_exit), with, without) { it.obeExit }
        RateRow(stringResource(R.string.tag_vibrations), with, without) { it.vibrations }
        RateRow(stringResource(R.string.tag_lucid_dream), with, without) { it.lucid }
        RateRow(stringResource(R.string.insights_row_bookmarked), with, without) { it.bookmarkedNights }
        val minutes = practice.obeMedianSitMinutes
        if (minutes != null) {
            val breaths = practice.obeMedianBreaths
            Text(
                text =
                if (breaths != null) {
                    stringResource(R.string.insights_obe_sits_breaths, minutes, breaths)
                } else {
                    stringResource(R.string.insights_obe_sits, minutes)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("insights_obe_median"),
            )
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
    val style = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(with, style = style, textAlign = TextAlign.End, modifier = Modifier.width(VALUE_WIDTH))
        Text(without, style = style, textAlign = TextAlign.End, modifier = Modifier.width(VALUE_WIDTH))
    }
}

@Composable
private fun SweetSpotCard(practice: PracticeInsights) {
    InsightCard(stringResource(R.string.insights_sweet_title), "insights_sweet_spot") {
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
    InsightCard(stringResource(R.string.insights_rem_title), "insights_rem") {
        val body = MaterialTheme.typography.bodyMedium
        when (state.health) {
            HealthAccess.UNAVAILABLE -> Text(stringResource(R.string.health_unavailable), style = body)

            HealthAccess.NOT_GRANTED -> {
                Text(stringResource(R.string.health_explain), style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onSyncWearable, modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("insights_health_sync")) {
                    Text(stringResource(R.string.health_sync))
                }
                if (state.healthDenied) HealthDenied(onOpenHealthConnect, "insights_health_settings")
            }

            HealthAccess.GRANTED -> {
                val rem = state.rem
                if (rem == null) {
                    Text(stringResource(R.string.health_reading), style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(stringResource(R.string.insights_rem_synced, rem.syncedNights), style = body, modifier = Modifier.testTag("insights_rem_synced"))
                    Text(hitRateText(rem.hitRate), style = body, modifier = Modifier.testTag("insights_rem_hit_rate"))
                    GateAdviceBlock(state, rem, onTuneGate)
                }
            }
        }
        GateLine(state, onResetGate)
    }
}

@Composable
private fun GateAdviceBlock(state: InsightsUiState, rem: RemOverview, onTuneGate: () -> Unit) {
    val advice = rem.advice
    val minutes = state.adviceGateMinutes
    if (advice == null || minutes == null) {
        Text(
            text = stringResource(R.string.insights_gate_needs_nights, RemWindowAdvisor.MIN_NIGHTS),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Text(
        text = stringResource(R.string.insights_rem_onset, offsetText(advice.medianOnsetMs), advice.nights),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.testTag("insights_rem_onset"),
    )
    Button(
        onClick = onTuneGate,
        enabled = !state.adviceApplied,
        modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag("insights_tune_gate"),
    ) {
        Text(
            if (state.adviceApplied) {
                stringResource(R.string.insights_gate_applied)
            } else {
                stringResource(R.string.insights_tune_gate, minutes / 60, minutes % 60)
            },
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
            style = MaterialTheme.typography.bodyMedium,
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
    OutlinedButton(onClick = onOpenHealthConnect, modifier = Modifier.fillMaxWidth().zenMinTouchTarget().testTag(tag)) {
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

private val VALUE_WIDTH = 88.dp
