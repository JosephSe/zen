package dev.zen.feature.liminal.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zen.core.designsystem.component.PracticeHeader
import dev.zen.core.designsystem.component.PracticeHeading
import dev.zen.feature.liminal.R
import dev.zen.feature.liminal.domain.ComparisonReport
import dev.zen.feature.liminal.domain.CountFraction
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.ui.summary.modeName
import java.util.Date
import java.text.DateFormat as JavaDateFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComparisonRouteScreen(
    viewModel: ComparisonViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshHealth() }
    ComparisonScreen(state = state, onBack = onBack, onProtocol = viewModel::setProtocol)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ComparisonScreen(
    state: ComparisonUiState,
    onBack: () -> Unit,
    onProtocol: (LiminalMode?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PracticeHeader(
                title = stringResource(R.string.compare_title),
                backLabel = stringResource(R.string.cd_back),
                onBack = onBack,
                backModifier = Modifier.testTag("compare_back"),
            )
        },
    ) { padding ->
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
                .testTag("compare_list"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.recall_comparison), style = PracticeHeading)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    shape = CircleShape,
                    selected = state.protocol == null,
                    onClick = { onProtocol(null) },
                    label = { Text(stringResource(R.string.compare_protocol_all)) },
                    modifier = Modifier.testTag("compare_protocol_all"),
                )
                LiminalMode.entries.forEach { mode ->
                    FilterChip(
                        shape = CircleShape,
                        selected = state.protocol == mode,
                        onClick = { onProtocol(mode) },
                        label = { Text(stringResource(modeName(mode))) },
                        modifier = Modifier.testTag("compare_protocol_${mode.name}"),
                    )
                }
            }
            val report = state.report
            if (state.loading || report == null) {
                Text(text = stringResource(R.string.compare_loading), style = MaterialTheme.typography.bodyLarge)
            } else {
                ComparisonBody(report, state)
            }
        }
    }
}

@Composable
private fun ComparisonBody(report: ComparisonReport, state: ComparisonUiState) {
    val context = LocalContext.current
    val date = remember { JavaDateFormat.getDateInstance(JavaDateFormat.MEDIUM) }
    val periodStart = report.periodStartWall
    val periodEnd = report.periodEndWall
    if (periodStart != null && periodEnd != null) {
        Text(
            text = stringResource(R.string.compare_period, date.format(Date(periodStart)), date.format(Date(periodEnd))),
            modifier = Modifier.testTag("compare_period"),
        )
    }
    RecallFractions(report)
    HorizontalDivider()
    Text(
        text = stringResource(R.string.compare_no_recollection, report.noRecollectionReported),
        modifier = Modifier.testTag("compare_no_recollection"),
    )
    Text(
        text = stringResource(R.string.compare_no_bookmark, report.noBookmark),
        modifier = Modifier.testTag("compare_no_bookmark"),
    )
    if (report.protocolMix.isNotEmpty()) {
        Text(
            text = protocolMixLabel(report.protocolMix),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("compare_protocols"),
        )
    }
    if (!state.sleepRead || report.rem == null) {
        Text(text = stringResource(R.string.compare_sleep_unread), modifier = Modifier.testTag("compare_sleep_unread"))
    } else {
        val rem = report.rem
        Text(
            text = stringResource(R.string.compare_rem, rem.inRem, rem.knownStage),
            modifier = Modifier.testTag("compare_rem"),
        )
        Text(text = stringResource(R.string.compare_rem_skipped, rem.skipped))
        Text(text = stringResource(R.string.compare_rem_uncertain, rem.uncertainDelivery))
        Text(text = stringResource(R.string.compare_rem_unknown, rem.unknownStage))
        Text(
            text = stringResource(R.string.compare_rem_awake, rem.awakeLabelWithin3Min, rem.fullyCoveredFollowUp),
            modifier = Modifier.testTag("compare_awake"),
        )
        Text(text = stringResource(R.string.compare_rem_note), style = MaterialTheme.typography.bodySmall)
    }
    if (state.nightsNeedingSourceChoice > 0) {
        Text(
            text = stringResource(R.string.compare_source_choice, state.nightsNeedingSourceChoice),
            modifier = Modifier.testTag("compare_source_choice"),
        )
    }
}

@Composable
private fun protocolMixLabel(mix: Map<LiminalMode, Int>): String {
    val parts = ArrayList<String>(mix.size)
    for ((mode, count) in mix) {
        parts += stringResource(modeName(mode)) + " " + count
    }
    return parts.joinToString()
}

@Composable
private fun FractionLine(label: String, fraction: CountFraction, tag: String) {
    Text(
        text = stringResource(R.string.compare_fraction, label, fraction.numerator, fraction.denominator),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
    if (fraction.denominator > 0) {
        val share = fraction.numerator.toFloat() / fraction.denominator
        Box(
            Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.outlineVariant).clearAndSetSemantics {},
        ) {
            Box(
                Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).height(6.dp)
                    .background(MaterialTheme.colorScheme.onBackground, CircleShape),
            )
        }
    } else {
        Text(stringResource(R.string.recall_no_sample), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun RecallFractions(report: ComparisonReport) {
    Text(stringResource(R.string.recall_denominator), style = MaterialTheme.typography.bodyMedium)
    FractionLine(stringResource(R.string.compare_with), report.withEveningSit, "compare_with")
    FractionLine(stringResource(R.string.compare_without), report.withoutEveningSit, "compare_without")
    Text(
        text = stringResource(R.string.compare_not_completed, report.recallNotCompleted),
        modifier = Modifier.testTag("compare_not_completed"),
        style = MaterialTheme.typography.bodySmall,
    )
}
