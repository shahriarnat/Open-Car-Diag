package com.opencardiag.ui.fuel

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.LifecycleStartEffect
import com.opencardiag.R
import com.opencardiag.core.obd.fuel.FuelMethod
import com.opencardiag.core.obd.fuel.FuelObstacle
import com.opencardiag.core.obd.fuel.FuelSupport
import com.opencardiag.core.obd.fuel.FuelTrip
import com.opencardiag.core.obd.fuel.FuelUse
import com.opencardiag.data.CarFuelSettings
import com.opencardiag.ui.Hint
import com.opencardiag.ui.SectionCard
import com.opencardiag.ui.theme.HeroValueStyle
import com.opencardiag.ui.theme.LiveValueStyle
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

/** Fuel use in km/L, now and for this trip. Asks the car only while this page is visible. */
@Composable
fun FuelScreen(
    state: FuelUiState,
    onEvent: (FuelEvent) -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit = {},
) {
    LifecycleStartEffect(Unit) {
        onEvent(FuelEvent.SetActive(true))
        onStopOrDispose { onEvent(FuelEvent.SetActive(false)) }
    }
    var dialog by rememberSaveable { mutableStateOf<FuelDialog?>(null) }
    FuelContent(state, onEvent, onOpen = { dialog = it }, modifier = modifier, footer = footer)
    // Nobody should type while driving: a dialog left open goes away as soon as the car moves.
    dialog?.takeIf { state.canEdit }?.let { FuelDialogHost(it, state, onEvent, onDismiss = { dialog = null }) }
}

@Composable
internal fun FuelContent(
    state: FuelUiState,
    onEvent: (FuelEvent) -> Unit,
    onOpen: (FuelDialog) -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit = {},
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
            val method = state.method
            when (val support = state.support) {
                null -> {
                    Text(stringResource(R.string.economy_checking), style = MaterialTheme.typography.bodyLarge)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                is FuelSupport.Unavailable -> {
                    SectionCard(stringResource(R.string.economy_none_title)) {
                        Text(stringResource(support.obstacle.text), style = MaterialTheme.typography.bodyMedium)
                    }
                }

                is FuelSupport.Available -> {
                    if (state.needsEngineSize) {
                        EngineSizeCard(onEnter = { onOpen(FuelDialog.ENGINE_SIZE) })
                    } else {
                        NowCard(state)
                        TripCard(state.use, onReset = { onEvent(FuelEvent.ResetTrip) })
                        if (method != null) CalculationCard(state, method, onEvent, onOpen)
                    }
                    Hint(stringResource(R.string.economy_safety))
                }
            }
            footer()
        }
    }
}

/** Without the engine size there is no number at all: a guessed size would show a wrong one. */
@Composable
private fun EngineSizeCard(onEnter: () -> Unit) {
    SectionCard(stringResource(R.string.economy_engine_size)) {
        Text(stringResource(R.string.economy_engine_size_needed), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onEnter) { Text(stringResource(R.string.economy_engine_size_enter)) }
    }
}

@Composable
private fun NowCard(state: FuelUiState) {
    // Old values are not shown as if they were current.
    val use = state.use.takeUnless { state.isWaiting }
    val isStanding = use?.isMoving == false
    val value = if (isStanding) use.litresPerHour else use?.kmPerLitre
    val caption =
        when {
            use == null -> R.string.economy_waiting
            use.fuelCut -> R.string.economy_fuel_cut
            isStanding -> R.string.economy_standing
            else -> R.string.economy_recent
        }
    // One merged node, so TalkBack reads the label, the value and its unit together.
    Card(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                stringResource(R.string.economy_now),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MainFigure(value, HeroValueStyle.copy(textAlign = TextAlign.Center), Modifier.fillMaxWidth())
            Text(
                stringResource(if (isStanding) R.string.unit_lph else R.string.unit_kmpl),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(caption),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TripCard(
    use: FuelUse?,
    onReset: () -> Unit,
) {
    val average = use?.averageKmPerLitre
    SectionCard(stringResource(R.string.economy_trip)) {
        Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
            Text(
                stringResource(R.string.economy_average),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                MainFigure(average, LiveValueStyle, Modifier.alignByBaseline())
                Text(
                    stringResource(R.string.unit_kmpl),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        FigureRow(R.string.economy_per_100, average?.let { KM_100 / it }, digits = 1, unit = R.string.unit_l100)
        FigureRow(R.string.economy_distance, use?.distanceKm, digits = 1, unit = R.string.unit_km)
        FigureRow(R.string.economy_used, use?.litres, digits = 2, unit = R.string.unit_litre)
        if (average == null) Hint(stringResource(R.string.economy_average_soon))
        Hint(stringResource(R.string.economy_open_hint))
        OutlinedButton(onClick = onReset, enabled = use != null) { Text(stringResource(R.string.economy_reset)) }
    }
}

private const val KM_100 = 100

@Composable
private fun CalculationCard(
    state: FuelUiState,
    method: FuelMethod,
    onEvent: (FuelEvent) -> Unit,
    onOpen: (FuelDialog) -> Unit,
) {
    val settings = state.settings
    SectionCard(stringResource(R.string.economy_method_title)) {
        Text(stringResource(method.text), style = MaterialTheme.typography.bodyMedium)
        if (method.needsEngineSize) {
            FigureRow(R.string.economy_engine_size, settings.engineCc?.toDouble(), digits = 0, R.string.unit_cc) {
                TextButton(onClick = { onOpen(FuelDialog.ENGINE_SIZE) }, enabled = state.canEdit) {
                    Text(stringResource(R.string.economy_change))
                }
            }
        }
        if (settings.isCorrected) {
            val percent = (settings.correction - 1) * 100
            FigureRow(R.string.economy_correction, percent, digits = 0, R.string.unit_percent, showSign = true) {
                TextButton(onClick = { onEvent(FuelEvent.RemoveCorrection) }, enabled = state.canEdit) {
                    Text(stringResource(R.string.economy_remove))
                }
            }
        }
        OutlinedButton(onClick = { onOpen(FuelDialog.CORRECTION) }, enabled = state.canCorrect) {
            Text(stringResource(R.string.economy_correct))
        }
        // Says why the buttons are off.
        if (!state.canEdit) {
            Hint(stringResource(R.string.economy_stop_first))
        } else if (!state.canCorrect) {
            Hint(stringResource(R.string.economy_correct_too_early, figure(FuelTrip.MIN_CORRECTION_KM, digits = 0)))
        }
        if (method != FuelMethod.ECU_RATE) Hint(stringResource(R.string.economy_petrol_only))
    }
}

@get:StringRes
private val FuelMethod.text: Int
    get() =
        when (this) {
            FuelMethod.ECU_RATE -> R.string.economy_method_ecu
            FuelMethod.AIR_FLOW -> R.string.economy_method_air
            FuelMethod.ABSOLUTE_LOAD -> R.string.economy_method_load
            FuelMethod.MANIFOLD_PRESSURE -> R.string.economy_method_pressure
        }

@get:StringRes
private val FuelObstacle.text: Int
    get() =
        when (this) {
            FuelObstacle.NO_SENSORS -> R.string.economy_none_sensors
            FuelObstacle.DIESEL -> R.string.economy_none_diesel
            FuelObstacle.OTHER_FUEL -> R.string.economy_none_other
        }

@PreviewLightDark
@PreviewFontScale
@Composable
private fun FuelPreview() {
    OcdTheme {
        FuelContent(
            state =
                FuelUiState(
                    support = FuelSupport.Available(FuelMethod.MANIFOLD_PRESSURE),
                    settings = CarFuelSettings(engineCc = 1600, correction = 1.08),
                    use =
                        FuelUse(
                            litresPerHour = 5.2,
                            kmPerLitre = 14.3,
                            fuelCut = false,
                            isMoving = true,
                            distanceKm = 12.4,
                            litres = 0.98,
                            averageKmPerLitre = 12.7,
                        ),
                    isWaiting = false,
                ),
            onEvent = {},
            onOpen = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun FuelNeedsEngineSizePreview() {
    OcdTheme {
        FuelContent(
            state = FuelUiState(support = FuelSupport.Available(FuelMethod.MANIFOLD_PRESSURE)),
            onEvent = {},
            onOpen = {},
        )
    }
}
