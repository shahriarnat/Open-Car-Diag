package com.opencardiag.ui.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opencardiag.R
import com.opencardiag.data.NumberInput
import com.opencardiag.garage.ServicePlan
import com.opencardiag.garage.ServiceRecord
import com.opencardiag.garage.ServiceType
import com.opencardiag.garage.Vehicle
import com.opencardiag.ui.theme.Spacing

/** Shows the dialog named by [ServicesUiState.editor]. */
@Composable
fun ServicesEditorHost(
    state: ServicesUiState,
    onEvent: (ServicesEvent) -> Unit,
) {
    val close = { onEvent(ServicesEvent.CloseEditor) }
    // A refused odometer value is explained in the dialog itself, where the user is looking.
    val readingError =
        when (state.message) {
            ServicesMessage.READING_TOO_LOW -> stringResource(R.string.reading_too_low)
            ServicesMessage.READING_TOO_HIGH -> stringResource(R.string.reading_too_high)
            else -> null
        }
    when (val editor = state.editor) {
        null -> {
            Unit
        }

        is Editor.VehicleForm -> {
            VehicleDialog(editor.vehicle, onEvent, close)
        }

        is Editor.RecordForm -> {
            RecordDialog(editor, state, readingError, onEvent, close)
        }

        is Editor.PlanForm -> {
            PlanDialog(editor, onEvent, close)
        }

        is Editor.ReadingForm -> {
            ReadingDialog(editor, state.today, readingError, onEvent, close)
        }

        is Editor.ConfirmDeleteVehicle -> {
            ConfirmDialog(
                text = stringResource(R.string.vehicle_delete_confirm, editor.vehicle.name),
                onConfirm = { onEvent(ServicesEvent.DeleteVehicle(editor.vehicle.id)) },
                onDismiss = close,
            )
        }

        is Editor.ConfirmDeleteRecord -> {
            ConfirmDialog(
                text = stringResource(R.string.record_delete_confirm),
                onConfirm = { onEvent(ServicesEvent.DeleteRecord(editor.record.id)) },
                onDismiss = close,
            )
        }
    }
}

@Composable
private fun ConfirmDialog(
    text: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
            ) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
