package com.opencardiag.ui.history

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.opencardiag.R
import com.opencardiag.ui.Hint
import com.opencardiag.ui.fuel.figure
import com.opencardiag.ui.theme.Spacing

/** Starts a recording; hidden while one runs, because [RecordingStatus] then has the stop button. */
@Composable
fun RecordButton(
    state: RecordingUiState,
    enabled: Boolean,
    onStart: () -> Unit,
) {
    if (state.isRecording) return
    TextButton(onClick = onStart, enabled = enabled) { IconLabel(R.drawable.ic_record, R.string.recording_start) }
}

@Composable
fun RecordingStatus(
    state: RecordingUiState,
    onStop: () -> Unit,
) {
    if (!state.isRecording) return
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            stringResource(R.string.recording_running, figure(state.rows.toDouble(), digits = 0)),
            style = MaterialTheme.typography.bodyMedium,
        )
        Hint(stringResource(R.string.recording_keep_open))
        OutlinedButton(onClick = onStop) { IconLabel(R.drawable.ic_stop, R.string.recording_stop) }
    }
}

/** Shown on the other tabs, so nobody drives home with a recording that stands still. */
@Composable
fun RecordingPausedBar(state: RecordingUiState) {
    if (!state.isRecording || !state.isPaused) return
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.recording_paused),
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun IconLabel(
    icon: Int,
    @StringRes text: Int,
) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Text(stringResource(text), modifier = Modifier.padding(start = Spacing.sm))
}
