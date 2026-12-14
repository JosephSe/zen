package dev.zen.feature.liminal.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import dev.zen.core.designsystem.component.InstrumentCard
import dev.zen.core.designsystem.component.InstrumentGhostButton
import dev.zen.core.designsystem.component.InstrumentPrimaryButton
import dev.zen.core.designsystem.component.RecessedWell
import dev.zen.core.designsystem.component.SectionEyebrow
import dev.zen.core.designsystem.component.StatusBadge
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
                TopAppBar(
                    title = { Text(stringResource(R.string.insights_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.zenMinTouchTarget()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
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
            // 1. Neural Correlation Engine Hero Eyebrow + 2-Column KPI Cards
            SectionEyebrow(
                label = stringResource(R.string.insights_neural_engine),
                trailing = stringResource(R.string.insights_offline_computed),
                dotColor = MaterialTheme.colorScheme.primary,
                labelColor = MaterialTheme.colorScheme.primary,
            )

            HeroKpiRow(state = state)

            val practice = state.practice
            if (!state.loading && state.nights == 0) {
                InstrumentCard {
                    Text(
                        text = stringResource(R.string.insights_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("insights_empty"),
                    )
                }
            } else if (practice != null) {
                // 2. Kriya Sadhana Matrix
                PracticeCard(practice, state.nights)
                // 3. Sweet Spot Calibration Card
                SweetSpotCard(practice)
            }

            // 4. Hypnogram Architecture + Wearable REM / Dynamic Gate Tuning
            RemCard(state, onSyncWearable, onOpenHealthConnect, onTuneGate, onResetGate)

            // 5. Zero-Telemetry Security Footer
            ZeroTelemetryCard()
        }
    }
}

@Composable
private fun HeroKpiRow(state: InsightsUiState) {
    val remPct = state.rem?.hitRate?.pct?.roundToInt()
    val withSit = state.comparison?.withEveningSit
    val recallFraction = withSit?.let { "${it.numerator}/${it.denominator}" } ?: "—"

    val remTile: @Composable (Modifier) -> Unit = { m ->
        KpiTile(
            label = stringResource(R.string.insights_kpi_rem_hit),
            value = remPct?.let { "$it%" } ?: "—",
            caption = stringResource(R.string.insights_kpi_rem_sub),
            icon = Icons.Rounded.RadioButtonChecked,
            modifier = m,
        )
    }
    val boostTile: @Composable (Modifier) -> Unit = { m ->
        KpiTile(
            label = stringResource(R.string.insights_kpi_boost),
            value = recallFraction,
            caption = stringResource(R.string.insights_kpi_boost_sub),
            icon = Icons.Rounded.Bolt,
            modifier = m,
        )
    }
    if (isLargeFontScale()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            remTile(Modifier.fillMaxWidth())
            boostTile(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            remTile(Modifier.weight(1f))
            boostTile(Modifier.weight(1f))
        }
    }
}

@Composable
private fun KpiTile(
    label: String,
    value: String,
    caption: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
) {
    InstrumentCard(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = ZenTheme.typographyTokens.labelStatus,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = value,
            style = ZenTheme.typographyTokens.timerMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = caption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PracticeCard(practice: PracticeInsights, nightsCount: Int) {
    InstrumentCard(modifier = Modifier.testTag("insights_practice")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ShowChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.insights_practice_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            StatusBadge(text = "N=$nightsCount")
        }

        val minutes = practice.obeMedianSitMinutes
        if (minutes != null) {
            val breaths = practice.obeMedianBreaths
            RecessedWell(contentPadding = PaddingValues(12.dp)) {
                Text(
                    text = stringResource(R.string.insights_median_calibration),
                    style = ZenTheme.typographyTokens.labelStatus,
                    color = MaterialTheme.colorScheme.outline,
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "$minutes",
                        style = ZenTheme.typographyTokens.timerMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "MIN",
                        style = ZenTheme.typographyTokens.labelMono,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                    if (breaths != null) {
                        Text(
                            text = "/",
                            style = ZenTheme.typographyTokens.cadenceMetric,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                        Text(
                            text = "$breaths",
                            style = ZenTheme.typographyTokens.timerMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "BREATHS",
                            style = ZenTheme.typographyTokens.labelMono,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                }
                Text(
                    text =
                    if (breaths != null) {
                        stringResource(R.string.insights_obe_sits_breaths, minutes, breaths)
                    } else {
                        stringResource(R.string.insights_obe_sits, minutes)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("insights_obe_median"),
                )
            }
        }

        Text(
            text = stringResource(R.string.insights_practice_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val with = practice.withSadhana
        val without = practice.withoutSadhana
        RecessedWell(contentPadding = PaddingValues(12.dp)) {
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
    val labelStyle = if (header) ZenTheme.typographyTokens.labelStatus else MaterialTheme.typography.bodySmall
    val valStyle = if (header) ZenTheme.typographyTokens.labelStatus else ZenTheme.typographyTokens.labelMono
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
    InstrumentCard(modifier = Modifier.testTag("insights_sweet_spot")) {
        SectionEyebrow(
            label = stringResource(R.string.insights_sweet_title),
            trailing = if (practice.sweetSpots > 0) "${practice.sweetSpots} LOCKED" else null,
            trailingColor = MaterialTheme.colorScheme.primary,
        )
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
    InstrumentCard(
        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f),
        modifier = Modifier.testTag("insights_rem"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.insights_hypnogram_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.insights_hypnogram_sub),
                    style = ZenTheme.typographyTokens.labelMono,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            StatusBadge(
                text =
                when (state.health) {
                    HealthAccess.GRANTED -> "SYNCED"
                    HealthAccess.NOT_GRANTED -> "OPT-IN"
                    HealthAccess.UNAVAILABLE -> "OFFLINE"
                },
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                contentColor = MaterialTheme.colorScheme.secondary,
            )
        }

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
                InstrumentPrimaryButton(
                    text = stringResource(R.string.health_sync),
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
    RecessedWell(
        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Watch,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.insights_rem_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            StatusBadge(
                text = "DYNAMIC GATE",
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                contentColor = MaterialTheme.colorScheme.secondary,
            )
        }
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
        InstrumentPrimaryButton(
            text =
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

@Composable
private fun ZeroTelemetryCard() {
    InstrumentCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.insights_zero_telemetry_title),
                    style = ZenTheme.typographyTokens.labelStatus,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusBadge(
                text = stringResource(R.string.insights_local_sqlite_badge),
                contentColor = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = stringResource(R.string.insights_private),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
    InstrumentGhostButton(
        text = stringResource(R.string.health_open_settings),
        onClick = onOpenHealthConnect,
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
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
