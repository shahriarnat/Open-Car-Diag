package com.opencardiag.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.opencardiag.R
import com.opencardiag.data.SavedRecording
import com.opencardiag.ui.history.RecordButton
import com.opencardiag.ui.history.RecordingStatus
import com.opencardiag.ui.history.RecordingUiState
import com.opencardiag.ui.history.RecordingsCard
import com.opencardiag.ui.theme.LiveValueStyle
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

/** Polls only while this screen is visible and the app is in the foreground. */
@Composable
fun LiveScreen(
    state: MainUiState,
    onEvent: (MainEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    LifecycleStartEffect(Unit) {
        onEvent(MainEvent.SetLiveActive(true))
        onStopOrDispose { onEvent(MainEvent.SetLiveActive(false)) }
    }
    LiveContent(state.live, state.tileChoices.size, onEvent, modifier, state.recording, state.history.recordings)
    state.chart?.let { LiveChartSheet(it, onDismiss = { onEvent(MainEvent.CloseChart) }) }
    if (state.showTileEditor) TileEditorSheet(state.tileChoices, onEvent)
}

/** @param supportedCount values this car supports, hidden ones included. */
@Composable
fun LiveContent(
    items: List<LiveItem>,
    supportedCount: Int,
    onEvent: (MainEvent) -> Unit,
    modifier: Modifier = Modifier,
    recording: RecordingUiState = RecordingUiState(),
    recordings: List<SavedRecording> = emptyList(),
) {
    if (supportedCount == 0) {
        Text(
            stringResource(R.string.live_none_supported),
            modifier = modifier.padding(Spacing.lg),
            style = MaterialTheme.typography.bodyLarge,
        )
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            // Wraps with large fonts.
            FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                RecordButton(recording, items.isNotEmpty(), onStart = { onEvent(MainEvent.StartRecording) })
                TextButton(onClick = { onEvent(MainEvent.OpenTileEditor) }) {
                    Icon(
                        painterResource(R.drawable.ic_edit),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Text(stringResource(R.string.live_edit_tiles), modifier = Modifier.padding(start = Spacing.sm))
                }
            }
        }
        if (recording.isRecording) {
            item(key = "recording", span = { GridItemSpan(maxLineSpan) }) {
                RecordingStatus(recording, onStop = { onEvent(MainEvent.StopRecording) })
            }
        }
        if (items.isEmpty()) {
            item(key = "all_hidden", span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.live_all_hidden), style = MaterialTheme.typography.bodyLarge)
            }
        }
        items(items, key = { it.key }) { item ->
            LiveTile(item, onClick = { onEvent(MainEvent.OpenChart(item.key)) })
        }
        item(key = "recordings", span = { GridItemSpan(maxLineSpan) }) {
            RecordingsCard(recordings) { onEvent(MainEvent.History(it)) }
        }
    }
}

@Composable
private fun LiveTile(
    item: LiveItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val value = item.value?.let { Labels.formatValue(it, item.unit, locale) } ?: stringResource(R.string.value_unknown)
    val status = NormalRanges.status(item.key, item.value)
    val abnormal = status != RangeStatus.NORMAL
    // One merged node so TalkBack reads "label, value unit" together, then offers "show chart".
    Card(
        modifier =
            modifier
                .clip(CardDefaults.shape)
                .clickable(
                    onClickLabel = stringResource(R.string.live_open_chart),
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {},
        colors =
            if (abnormal) {
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            } else {
                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
            },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            val secondary = if (abnormal) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant
            Text(
                pidLabel(item.key),
                style = MaterialTheme.typography.labelLarge,
                color = secondary,
            )
            // Values glow in the brand turquoise, like an instrument cluster; out of range they turn red; a missing
            // value stays neutral.
            Text(
                value,
                style = LiveValueStyle,
                color =
                    when {
                        item.value == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        abnormal -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
            )
            Text(
                stringResource(Labels.unit(item.unit)),
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
            // Never color alone: an icon and words say the value is out of range. The line is always laid out, and
            // only hidden in range, so every tile keeps the same height and the grid rows stay aligned.
            OutOfRange(status)
        }
    }
}

@Composable
private fun OutOfRange(status: RangeStatus) {
    val hidden = status == RangeStatus.NORMAL
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (hidden) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier,
    ) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Text(
            stringResource(if (status == RangeStatus.HIGH) R.string.live_high else R.string.live_low),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun LivePreview() {
    OcdTheme {
        LiveContent(
            items =
                listOf(
                    LiveItem("engine_rpm", "rpm", 820.0),
                    LiveItem("coolant_temp", "°C", 88.0),
                    LiveItem("module_voltage", "V", 14.1),
                    LiveItem("ltft_b1", "%", 12.5),
                    LiveItem("vehicle_speed", "km/h", null),
                ),
            supportedCount = 5,
            onEvent = {},
        )
    }
}
