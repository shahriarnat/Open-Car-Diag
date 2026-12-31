package com.opencardiag.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.opencardiag.R
import com.opencardiag.data.AdapterAvailability
import com.opencardiag.data.AdapterInfo
import com.opencardiag.data.ConnectionSource
import com.opencardiag.data.LocalNetworkAccess
import com.opencardiag.data.WifiEndpoint
import com.opencardiag.ui.car.CarCard
import com.opencardiag.ui.car.CarPickerDialog
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

@Composable
fun ConnectContent(
    state: MainUiState,
    onEvent: (MainEvent) -> Unit,
    onRequestPermission: () -> Unit,
    onConnectWifi: (ConnectionSource.Wifi) -> Unit,
    onShowPortGuide: () -> Unit,
    onShowSavedData: () -> Unit,
    onShowLights: () -> Unit,
    modifier: Modifier = Modifier,
    localNetworkDenied: Boolean = false,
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
            Text(stringResource(R.string.connect_title), style = MaterialTheme.typography.headlineMedium)
            DrivingWarning()
            ConnectionProgress(state.connection, onRetry = { onEvent(MainEvent.Retry) })
            // After a failed or closed connection: the raw traffic is what a bug report needs.
            if (state.canShareLog && !state.isBusy) {
                OutlinedButton(onClick = { onEvent(MainEvent.ShareLog) }) {
                    Icon(
                        painterResource(R.drawable.ic_share),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Text(stringResource(R.string.share_last_log), modifier = Modifier.padding(start = Spacing.sm))
                }
            }
            DemoCard(enabled = !state.isBusy, onClick = { onEvent(MainEvent.Connect(ConnectionSource.Demo)) })
            var picking by rememberSaveable { mutableStateOf(false) }
            CarCard(state.car, state.ecuProfileId, enabled = !state.isBusy, onChange = { picking = true })
            if (picking) {
                CarPickerDialog(
                    onDismiss = { picking = false },
                    onAuto = {
                        onEvent(MainEvent.SelectCar(null))
                        picking = false
                    },
                    onPick = {
                        onEvent(MainEvent.SelectCar(it))
                        picking = false
                    },
                )
            }
            AdapterSection(state, onEvent, onRequestPermission)
            WifiCard(enabled = !state.isBusy, permissionDenied = localNetworkDenied, onConnect = onConnectWifi)
            LinkButton(R.string.lights_open, R.drawable.light_engine, onShowLights)
            LinkButton(R.string.port_guide_open, R.drawable.ic_info, onShowPortGuide)
            if (state.scan.saved.isNotEmpty() || !state.history.isEmpty) {
                LinkButton(R.string.saved_data_title, R.drawable.ic_search, onShowSavedData)
            }
        }
    }
}

@Composable
private fun LinkButton(
    @StringRes text: Int,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Text(stringResource(text), modifier = Modifier.padding(start = Spacing.sm))
    }
}

@Composable
private fun DrivingWarning(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
    ) {
        Row(modifier = Modifier.padding(Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Icon(painterResource(R.drawable.ic_warning), contentDescription = null)
            Text(stringResource(R.string.driving_warning), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ConnectionProgress(
    connection: ConnectionUi,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val text =
        when (connection) {
            is ConnectionUi.Connecting -> {
                when (connection.step) {
                    ConnectStep.ADAPTER -> stringResource(R.string.step_adapter)
                    ConnectStep.INIT -> stringResource(R.string.step_init)
                    ConnectStep.SEARCH -> stringResource(R.string.step_search)
                }
            }

            is ConnectionUi.Failed -> {
                when (connection.reason) {
                    ConnectFailure.BLUETOOTH -> stringResource(R.string.error_bluetooth)
                    ConnectFailure.WIFI -> stringResource(R.string.error_wifi)
                    ConnectFailure.ADAPTER_NO_ANSWER -> stringResource(R.string.error_adapter_no_answer)
                    ConnectFailure.NO_ECU -> stringResource(R.string.error_no_ecu)
                    ConnectFailure.LINK_LOST -> stringResource(R.string.error_link_lost)
                }
            }

            else -> {
                return
            }
        }
    val failed = connection is ConnectionUi.Failed
    OutlinedCard(modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (failed) {
                Icon(
                    painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            } else {
                CircularProgressIndicator()
            }
            Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (failed) TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
    }
}

@Composable
private fun DemoCard(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_car), contentDescription = null)
            Column {
                Text(stringResource(R.string.demo_mode), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.demo_mode_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AdapterSection(
    state: MainUiState,
    onEvent: (MainEvent) -> Unit,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.paired_adapters),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onEvent(MainEvent.RefreshAdapters) }) { Text(stringResource(R.string.refresh)) }
        }
        when (val availability = state.availability) {
            AdapterAvailability.NoBluetooth -> {
                InfoText(stringResource(R.string.bluetooth_unavailable))
            }

            AdapterAvailability.BluetoothOff -> {
                InfoText(stringResource(R.string.bluetooth_off))
            }

            AdapterAvailability.NeedsPermission -> {
                InfoText(stringResource(R.string.bluetooth_permission_needed))
                Button(onClick = onRequestPermission) { Text(stringResource(R.string.grant_permission)) }
            }

            is AdapterAvailability.Ready -> {
                if (availability.adapters.isEmpty()) InfoText(stringResource(R.string.no_paired_adapters))
                availability.adapters.forEach { adapter ->
                    AdapterRow(
                        adapter = adapter,
                        enabled = !state.isBusy,
                        onClick = { onEvent(MainEvent.Connect(ConnectionSource.Bluetooth(adapter))) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AdapterRow(
    adapter: AdapterInfo,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_bluetooth), contentDescription = null)
            Column(modifier = Modifier.weight(1f)) {
                Text(adapter.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    adapter.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(stringResource(R.string.connect), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun WifiCard(
    enabled: Boolean,
    permissionDenied: Boolean,
    onConnect: (ConnectionSource.Wifi) -> Unit,
    modifier: Modifier = Modifier,
) {
    var host by rememberSaveable { mutableStateOf(WifiEndpoint.DEFAULT_HOST) }
    var port by rememberSaveable { mutableStateOf(WifiEndpoint.DEFAULT_PORT.toString()) }
    val endpoint = WifiEndpoint.parse(host, port)
    // Addresses and ports read left to right in every language.
    val ltr = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr)
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_wifi), contentDescription = null)
                Text(stringResource(R.string.wifi_adapter_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(R.string.wifi_adapter_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.wifi_host)) },
                    singleLine = true,
                    textStyle = ltr,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(2f),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it },
                    label = { Text(stringResource(R.string.wifi_port)) },
                    singleLine = true,
                    textStyle = ltr,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    modifier = Modifier.weight(1f),
                )
            }
            if (endpoint == null) {
                Text(
                    stringResource(R.string.wifi_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (permissionDenied) LocalNetworkDenied()
            Button(
                onClick = { endpoint?.let(onConnect) },
                enabled = enabled && endpoint != null,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.connect))
            }
        }
    }
}

@Composable
private fun LocalNetworkDenied(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
        )
        Text(
            stringResource(R.string.wifi_permission_denied),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { context.startActivity(LocalNetworkAccess.appSettingsIntent(context)) }) {
            Text(stringResource(R.string.open_settings))
        }
    }
}

@Composable
private fun InfoText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodyMedium)
}

@PreviewLightDark
@Composable
private fun ConnectPreview() {
    OcdTheme {
        ConnectContent(
            state =
                MainUiState(
                    availability = AdapterAvailability.Ready(listOf(AdapterInfo("00:1D:A5:68:98:8B", "OBDII"))),
                    connection = ConnectionUi.Failed(ConnectFailure.NO_ECU),
                ),
            onEvent = {},
            onRequestPermission = {},
            onConnectWifi = {},
            onShowPortGuide = {},
            onShowSavedData = {},
            onShowLights = {},
        )
    }
}
