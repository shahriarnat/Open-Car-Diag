package com.opencardiag.ui.fuel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.opencardiag.R
import com.opencardiag.data.NumberInput
import com.opencardiag.ui.FormDialog
import com.opencardiag.ui.Hint
import com.opencardiag.ui.NumberField

internal enum class FuelDialog { ENGINE_SIZE, CORRECTION }

@Composable
internal fun FuelDialogHost(
    dialog: FuelDialog,
    state: FuelUiState,
    onEvent: (FuelEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val save = { event: FuelEvent ->
        onEvent(event)
        onDismiss()
    }
    when (dialog) {
        FuelDialog.ENGINE_SIZE -> EngineSizeDialog(onSave = { save(FuelEvent.SetEngineSize(it)) }, onDismiss)
        FuelDialog.CORRECTION -> CorrectionDialog(state, onSave = { save(FuelEvent.Correct(it)) }, onDismiss)
    }
}

@Composable
private fun EngineSizeDialog(
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var showError by rememberSaveable { mutableStateOf(false) }
    val sizes = FuelUiState.ENGINE_CC
    val cc = NumberInput.parseInt(text)?.takeIf { it in sizes }
    val error =
        stringResource(
            R.string.economy_engine_size_error,
            figure(sizes.first.toDouble(), digits = 0),
            figure(sizes.last.toDouble(), digits = 0),
        )
    FormDialog(
        title = stringResource(R.string.economy_engine_size),
        onDismiss = onDismiss,
        onSave = { if (cc == null) showError = true else onSave(cc) },
    ) {
        NumberField(
            value = text,
            onValueChange = { text = it },
            label = stringResource(R.string.economy_engine_size_field),
            error = error.takeIf { showError && cc == null },
        )
        Hint(stringResource(R.string.economy_engine_size_hint))
    }
}

@Composable
private fun CorrectionDialog(
    state: FuelUiState,
    onSave: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var showError by rememberSaveable { mutableStateOf(false) }
    val real = NumberInput.parseDecimal(text)
    val error =
        when {
            real == null -> R.string.economy_correct_number
            state.correctionFor(real) == null -> R.string.economy_correct_too_far
            else -> null
        }
    FormDialog(
        title = stringResource(R.string.economy_correct),
        onDismiss = onDismiss,
        onSave = { if (real == null || error != null) showError = true else onSave(real) },
    ) {
        Hint(stringResource(R.string.economy_correct_app, figure(state.use?.averageKmPerLitre, digits = 1)))
        NumberField(
            value = text,
            onValueChange = { text = it },
            label = stringResource(R.string.economy_correct_field),
            error = error?.takeIf { showError }?.let { stringResource(it) },
            keyboardType = KeyboardType.Decimal,
        )
        Hint(stringResource(R.string.economy_correct_hint))
    }
}
