package com.opencardiag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.opencardiag.R
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TileEditorSheet(
    choices: List<TileChoice>,
    onEvent: (MainEvent) -> Unit,
) {
    // Fully expanded: half-open, the Done and Reset buttons would be below the fold.
    ModalBottomSheet(
        onDismissRequest = { onEvent(MainEvent.CloseTileEditor) },
        sheetState =
            rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
    ) {
        TileEditorContent(choices, onEvent, Modifier.padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl))
    }
}

/** Show/hide and reorder with buttons rather than drag, so it works with TalkBack and large fonts. */
@Composable
fun TileEditorContent(
    choices: List<TileChoice>,
    onEvent: (MainEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(stringResource(R.string.tile_editor_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.tile_editor_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
            itemsIndexed(choices, key = { _, choice -> choice.key }) { index, choice ->
                TileRow(
                    choice = choice,
                    canMoveUp = index > 0,
                    canMoveDown = index < choices.lastIndex,
                    onEvent = onEvent,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onEvent(MainEvent.ResetTiles) }) { Text(stringResource(R.string.tile_reset)) }
            Spacer(Modifier.weight(1f))
            Button(onClick = { onEvent(MainEvent.CloseTileEditor) }) { Text(stringResource(R.string.done)) }
        }
    }
}

@Composable
private fun TileRow(
    choice: TileChoice,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEvent: (MainEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = pidLabel(choice.key)
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = choice.visible,
                        role = Role.Checkbox,
                        onValueChange = { onEvent(MainEvent.ToggleTile(choice.key)) },
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Checkbox(checked = choice.visible, onCheckedChange = null)
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
        IconButton(onClick = { onEvent(MainEvent.MoveTile(choice.key, up = true)) }, enabled = canMoveUp) {
            Icon(painterResource(R.drawable.ic_arrow_up), stringResource(R.string.tile_move_up, label))
        }
        IconButton(onClick = { onEvent(MainEvent.MoveTile(choice.key, up = false)) }, enabled = canMoveDown) {
            Icon(painterResource(R.drawable.ic_arrow_down), stringResource(R.string.tile_move_down, label))
        }
    }
}

@PreviewLightDark
@Composable
private fun TileEditorPreview() {
    OcdTheme {
        TileEditorContent(
            choices =
                listOf(
                    TileChoice("engine_rpm", visible = true),
                    TileChoice("vehicle_speed", visible = true),
                    TileChoice("coolant_temp", visible = false),
                ),
            onEvent = {},
            modifier = Modifier.padding(Spacing.lg),
        )
    }
}
