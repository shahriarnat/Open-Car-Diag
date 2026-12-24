package com.opencardiag.ui.scan

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.opencardiag.R
import com.opencardiag.ui.MainEvent
import com.opencardiag.ui.SectionCard

/** The only test that makes the car do something, so it always asks first. */
@Composable
fun EvapTestCard(
    showConfirm: Boolean,
    onEvent: (MainEvent) -> Unit,
) {
    SectionCard(stringResource(R.string.evap_title)) {
        Text(stringResource(R.string.evap_desc), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { onEvent(MainEvent.RequestEvapTest) }) { Text(stringResource(R.string.evap_start)) }
    }
    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { onEvent(MainEvent.DismissEvapTest) },
            icon = { Icon(painterResource(R.drawable.ic_warning), contentDescription = null) },
            title = { Text(stringResource(R.string.evap_dialog_title)) },
            text = { Text(stringResource(R.string.evap_dialog_message)) },
            confirmButton = {
                TextButton(onClick = { onEvent(MainEvent.ConfirmEvapTest) }) {
                    Text(stringResource(R.string.evap_start), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(MainEvent.DismissEvapTest) }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
