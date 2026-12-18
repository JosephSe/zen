package dev.zen.feature.liminal.ui.summary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.zen.core.designsystem.component.PracticeButton
import dev.zen.core.designsystem.component.PracticeTitle
import dev.zen.core.designsystem.theme.zenMinTouchTarget
import dev.zen.feature.liminal.R
import dev.zen.core.common.BuildConfig as Trials

/**
 * First light (plan 0004 §6.5, U4.1). Words and kept recordings only.
 * The chart stays hidden until Save, Later, or an explicit evidence request.
 * Nothing here plays audio.
 */
@Composable
internal fun FirstLightRecall(
    note: String,
    hasRecordings: Boolean,
    onNoteChange: (String) -> Unit,
    onSave: () -> Unit,
    onLater: () -> Unit,
    onUseDaytimeLight: () -> Unit,
    onShowEvidence: () -> Unit,
    onArrange: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(top = 18.dp).testTag("recall_first_light"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.recall_title),
            style = PracticeTitle,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag("recall_title"),
        )
        OutlinedTextField(
            value = note,
            onValueChange = onNoteChange,
            modifier = Modifier.fillMaxWidth().testTag("recall_note"),
            label = { Text(stringResource(R.string.recall_hint)) },
            shape = RoundedCornerShape(20.dp),
            minLines = 5,
            maxLines = 10,
        )
        if (hasRecordings) {
            Text(
                text = stringResource(R.string.recall_keep_recordings),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testTag("recall_keep_recordings"),
            )
        }
        Text(
            text = stringResource(R.string.recall_keyboard_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PracticeButton(
                label = stringResource(R.string.recall_save),
                onClick = onSave,
                modifier = Modifier.weight(1f).testTag("recall_save"),
            )
            TextButton(
                onClick = onLater,
                modifier = Modifier.zenMinTouchTarget().testTag("recall_later"),
            ) {
                Text(stringResource(R.string.recall_later))
            }
        }
        if (Trials.DREAMS) {
            TextButton(
                onClick = onArrange,
                modifier = Modifier.zenMinTouchTarget().testTag("recall_arrange"),
            ) { Text("Arrange fragments") }
        }
        TextButton(
            onClick = onShowEvidence,
            modifier = Modifier.zenMinTouchTarget().testTag("recall_show_evidence"),
        ) {
            Text(stringResource(R.string.recall_show_evidence))
        }
        TextButton(
            onClick = onUseDaytimeLight,
            modifier = Modifier.zenMinTouchTarget().testTag("recall_daylight"),
        ) {
            Text(stringResource(R.string.recall_daylight))
        }
    }
}
