package com.opencardiag.ui.scan

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.opencardiag.R
import com.opencardiag.core.obd.capture.ScanProgress
import com.opencardiag.core.obd.capture.ScanStep
import com.opencardiag.data.SavedCapture
import com.opencardiag.data.ScanOptions
import com.opencardiag.ui.Dates
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

/**
 * The full vehicle scan: start and progress, the result, and the saved files.
 *
 * @param isConnected false when opened from the connect screen, where only the saved scans can be used.
 * @param actuators shown below the scan while connected: tests that do more than read.
 */
@Composable
fun ScanContent(
    state: ScanUiState,
    isConnected: Boolean,
    onEvent: (ScanEvent) -> Unit,
    modifier: Modifier = Modifier,
    actuators: @Composable () -> Unit = {},
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = Spacing.maxContentWidth)
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            if (isConnected) ScanCard(state, onEvent)
            state.result?.let { ScanResultCards(it, onShare = { name -> onEvent(ScanEvent.Share(name)) }) }
            SavedScansCard(state.saved, onEvent)
            if (isConnected) {
                OptionsCard(state.options, onEvent)
                actuators()
            }
        }
    }
    state.confirmDelete?.let { DeleteDialog(onEvent) }
}

/** The phone must not fall asleep in the middle of a scan: many phones then drop the Bluetooth link. */
@Composable
fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
internal fun ScanSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
internal fun ScanHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ScanCard(
    state: ScanUiState,
    onEvent: (ScanEvent) -> Unit,
) {
    ScanSection(stringResource(R.string.scan_title)) {
        val progress = state.progress
        if (progress == null) {
            Text(stringResource(R.string.scan_intro), style = MaterialTheme.typography.bodyMedium)
            ScanHint(stringResource(R.string.scan_time_hint))
            Button(onClick = { onEvent(ScanEvent.Start) }) { Text(stringResource(R.string.scan_start)) }
        } else {
            val step = stringResource(progress.step.label)
            Text(stringResource(R.string.scan_running), style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
            ScanHint(stringResource(R.string.scan_step_count, step, progress.done + 1, progress.total))
            OutlinedButton(onClick = { onEvent(ScanEvent.Stop) }) { Text(stringResource(R.string.scan_stop)) }
        }
    }
}

@get:StringRes
private val ScanStep.label: Int
    get() =
        when (this) {
            ScanStep.ADAPTER -> R.string.scan_step_adapter
            ScanStep.ECUS -> R.string.scan_step_ecus
            ScanStep.LIVE -> R.string.scan_step_live
            ScanStep.INFO -> R.string.scan_step_info
            ScanStep.CODES -> R.string.scan_step_codes
            ScanStep.FREEZE_FRAME -> R.string.scan_step_freeze_frame
            ScanStep.MONITORS -> R.string.scan_step_monitors
            ScanStep.MAKER_ID -> R.string.scan_step_maker_id
            ScanStep.MAKER_DATA -> R.string.scan_step_maker_data
            ScanStep.SAMPLES -> R.string.scan_step_samples
        }

@Composable
private fun SavedScansCard(
    saved: List<SavedCapture>,
    onEvent: (ScanEvent) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val context = LocalContext.current
    ScanSection(stringResource(R.string.scan_saved_title)) {
        if (saved.isEmpty()) {
            Text(stringResource(R.string.scan_saved_none), style = MaterialTheme.typography.bodyMedium)
            return@ScanSection
        }
        saved.forEach { file ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val date = Dates.formatDateTime(file.savedAtMillis, locale)
                val size = Formatter.formatShortFileSize(context, file.sizeBytes)
                TextButton(onClick = { onEvent(ScanEvent.Open(file.name)) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.scan_file_line, date, size), modifier = Modifier.fillMaxWidth())
                }
                IconButton(onClick = { onEvent(ScanEvent.Share(file.name)) }) {
                    Icon(painterResource(R.drawable.ic_share), stringResource(R.string.scan_share))
                }
                IconButton(onClick = { onEvent(ScanEvent.RequestDelete(file.name)) }) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.scan_delete))
                }
            }
        }
        ScanHint(stringResource(R.string.scan_saved_hint))
    }
}

@Composable
private fun OptionsCard(
    options: ScanOptions,
    onEvent: (ScanEvent) -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            OptionRow(R.string.scan_auto, R.string.scan_auto_hint, options.auto) {
                onEvent(ScanEvent.SetOptions(options.copy(auto = it)))
            }
            OptionRow(R.string.scan_maker, R.string.scan_maker_hint, options.makerData) {
                onEvent(ScanEvent.SetOptions(options.copy(makerData = it)))
            }
        }
    }
}

@Composable
private fun OptionRow(
    @StringRes title: Int,
    @StringRes hint: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(value = checked, onValueChange = onChange, role = Role.Switch)
                .padding(vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            ScanHint(stringResource(hint))
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = Spacing.md))
    }
}

@Composable
private fun DeleteDialog(onEvent: (ScanEvent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onEvent(ScanEvent.DismissDelete) },
        title = { Text(stringResource(R.string.scan_delete_title)) },
        text = { Text(stringResource(R.string.scan_delete_message)) },
        confirmButton = {
            TextButton(onClick = { onEvent(ScanEvent.ConfirmDelete) }) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(ScanEvent.DismissDelete) }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ScanPreview() {
    OcdTheme {
        ScanContent(
            state =
                ScanUiState(
                    progress = ScanProgress(ScanStep.MAKER_DATA, 120, 256),
                    saved = listOf(SavedCapture("scan-20260101-101500.json", 1_767_262_500_000, 48_000)),
                ),
            isConnected = true,
            onEvent = {},
        )
    }
}
