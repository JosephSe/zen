package dev.zen.app.ui.sanctum

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.zen.app.R
import dev.zen.core.designsystem.component.InstrumentAxis
import dev.zen.core.designsystem.component.QuietHeader
import dev.zen.core.designsystem.theme.ZenTheme

/**
 * Journal door destination (plan 0004 §2.1, U2.1).
 *
 * Calm, borderless list of inspection doors returning cleanly to Sanctum via Back.
 */
@Composable
fun JournalRouteScreen(
    onBack: () -> Unit,
    onOpenSitHistory: () -> Unit,
    onOpenNightHistory: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenComparison: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val spacing = ZenTheme.spacing
    Scaffold(
        modifier = modifier.fillMaxSize().testTag("journal_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            QuietHeader(
                title = stringResource(R.string.door_journal),
                onNavigateBack = onBack,
                backContentDescription = stringResource(R.string.cd_navigate_back),
                backTestTag = "journal_back_button",
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.pageGutter, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.journal_intro),
                style = ZenTheme.typographyTokens.secondaryReadable,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            InstrumentAxis()
            JournalDoorRow(
                title = stringResource(R.string.journal_sit_history_title),
                subtitle = stringResource(R.string.journal_sit_history_subtitle),
                onClick = onOpenSitHistory,
                testTag = "journal_sit_history",
            )
            InstrumentAxis()
            JournalDoorRow(
                title = stringResource(R.string.journal_night_history_title),
                subtitle = stringResource(R.string.journal_night_history_subtitle),
                onClick = onOpenNightHistory,
                testTag = "journal_night_history",
            )
            InstrumentAxis()
            JournalDoorRow(
                title = stringResource(R.string.journal_insights_title),
                subtitle = stringResource(R.string.journal_insights_subtitle),
                onClick = onOpenInsights,
                testTag = "journal_insights",
            )
            InstrumentAxis()
            JournalDoorRow(
                title = stringResource(R.string.journal_compare_title),
                subtitle = stringResource(R.string.journal_compare_subtitle),
                onClick = onOpenComparison,
                testTag = "journal_compare",
            )
            InstrumentAxis()
        }
    }
}

@Composable
private fun JournalDoorRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    val spacing = ZenTheme.spacing
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = spacing.primaryControlHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = subtitle,
                style = ZenTheme.typographyTokens.secondaryReadable,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
