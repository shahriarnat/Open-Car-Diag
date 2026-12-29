package com.opencardiag.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opencardiag.R
import com.opencardiag.data.ConnectionSource
import com.opencardiag.data.FileLogStore
import com.opencardiag.data.LocalNetworkAccess
import com.opencardiag.ui.fuel.FuelScreen
import com.opencardiag.ui.history.HistoryDeleteDialog
import com.opencardiag.ui.history.RecordingPausedBar
import com.opencardiag.ui.history.SavedTripsCard
import com.opencardiag.ui.lights.LightGuideScreen
import com.opencardiag.ui.lights.WarningLight
import com.opencardiag.ui.lights.milReading
import com.opencardiag.ui.scan.EvapTestCard
import com.opencardiag.ui.scan.SavedDataScreen
import com.opencardiag.ui.scan.ScanContent
import com.opencardiag.ui.scan.ScanProgressBar
import com.opencardiag.ui.theme.Spacing

private data class TabSpec(
    val tab: MainTab,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
)

private val Tabs =
    listOf(
        TabSpec(MainTab.LIVE, R.string.tab_live, R.drawable.ic_dashboard),
        TabSpec(MainTab.FUEL, R.string.tab_fuel, R.drawable.ic_fuel),
        TabSpec(MainTab.DTC, R.string.tab_dtc, R.drawable.ic_warning),
        TabSpec(MainTab.SCAN, R.string.tab_scan, R.drawable.ic_search),
    )

/** The guide to dashboard lights, over whatever is open. */
private enum class LightGuide { CLOSED, ALL, CHECK_ENGINE }

/** The Diagnostics section: connect screen, or live data and trouble codes once connected. */
@Composable
fun OcdApp(
    viewModel: MainViewModel,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onEvent = viewModel::onEvent
    var showPortGuide by rememberSaveable { mutableStateOf(false) }
    var showSavedData by rememberSaveable { mutableStateOf(false) }
    var lightGuide by rememberSaveable { mutableStateOf(LightGuide.CLOSED) }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            onEvent(MainEvent.RefreshAdapters)
        }
    val requestPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }
    var localNetworkDenied by rememberSaveable { mutableStateOf(false) }
    var pendingWifi by remember { mutableStateOf<ConnectionSource.Wifi?>(null) }
    val localNetworkLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            localNetworkDenied = !granted
            pendingWifi?.takeIf { granted }?.let { onEvent(MainEvent.Connect(it)) }
            pendingWifi = null
        }
    val context = LocalContext.current
    val connectWifi = { endpoint: ConnectionSource.Wifi ->
        if (LocalNetworkAccess.isGranted(context)) {
            localNetworkDenied = false
            onEvent(MainEvent.Connect(endpoint))
        } else {
            pendingWifi = endpoint
            localNetworkLauncher.launch(LocalNetworkAccess.PERMISSION)
        }
    }
    // Bluetooth may have been switched on or an adapter paired while the app was in the background.
    LifecycleResumeEffect(Unit) {
        onEvent(MainEvent.RefreshAdapters)
        onPauseOrDispose { }
    }
    ShareEffect(state.share, onHandled = { onEvent(MainEvent.ShareHandled) })

    val messageText = state.message?.let { stringResource(it.text) }
    LaunchedEffect(messageText) {
        if (messageText != null) {
            snackbarHostState.showSnackbar(messageText)
            onEvent(MainEvent.MessageShown)
        }
    }

    state.history.confirmDelete?.let { item -> HistoryDeleteDialog(item) { onEvent(MainEvent.History(it)) } }

    val connection = state.connection
    when {
        // First: it opens from a connected car too, which stays connected behind it.
        lightGuide != LightGuide.CLOSED -> {
            Scaffold(modifier = modifier, contentWindowInsets = SectionInsets) { padding ->
                LightGuideScreen(
                    mil = state.milReading,
                    onBack = { lightGuide = LightGuide.CLOSED },
                    onShowCodes = {
                        lightGuide = LightGuide.CLOSED
                        onEvent(MainEvent.SelectTab(MainTab.DTC))
                    },
                    modifier = Modifier.padding(padding),
                    focus = WarningLight.CHECK_ENGINE.takeIf { lightGuide == LightGuide.CHECK_ENGINE },
                )
            }
        }

        connection is ConnectionUi.Connected -> {
            ConnectedScaffold(state, connection, onEvent, { lightGuide = LightGuide.CHECK_ENGINE }, modifier)
        }

        showPortGuide -> {
            Scaffold(modifier = modifier, contentWindowInsets = SectionInsets) { padding ->
                PortGuideScreen(onBack = { showPortGuide = false }, modifier = Modifier.padding(padding))
            }
        }

        showSavedData -> {
            Scaffold(modifier = modifier, contentWindowInsets = SectionInsets) { padding ->
                SavedDataScreen(
                    state = state.scan,
                    history = state.history,
                    onEvent = { onEvent(MainEvent.Scan(it)) },
                    onHistoryEvent = { onEvent(MainEvent.History(it)) },
                    onBack = { showSavedData = false },
                    modifier = Modifier.padding(padding),
                )
            }
        }

        else -> {
            Scaffold(modifier = modifier, contentWindowInsets = SectionInsets) { padding ->
                ConnectContent(
                    state = state,
                    onEvent = onEvent,
                    onRequestPermission = requestPermission,
                    onConnectWifi = connectWifi,
                    localNetworkDenied = localNetworkDenied,
                    onShowPortGuide = { showPortGuide = true },
                    onShowSavedData = { showSavedData = true },
                    onShowLights = { lightGuide = LightGuide.ALL },
                    modifier = Modifier.padding(padding),
                )
            }
        }
    }
}

@get:StringRes
private val UserMessage.text: Int
    get() =
        when (this) {
            UserMessage.CODES_CLEARED -> R.string.codes_cleared
            UserMessage.CLEAR_FAILED -> R.string.clear_failed
            UserMessage.CLEAR_NOT_SUPPORTED -> R.string.clear_not_supported
            UserMessage.SAVE_FAILED -> R.string.log_save_failed
            UserMessage.SCAN_SAVED -> R.string.scan_saved_message
            UserMessage.SCAN_UNREADABLE -> R.string.scan_unreadable
            UserMessage.EVAP_STARTED -> R.string.evap_started
            UserMessage.EVAP_FAILED -> R.string.evap_failed
            UserMessage.EVAP_NOT_SUPPORTED -> R.string.evap_not_supported
            UserMessage.RECORDING_SAVED -> R.string.recording_saved
            UserMessage.HISTORY_UNREADABLE -> R.string.history_unreadable
        }

@Composable
private fun ConnectedScaffold(
    state: MainUiState,
    connection: ConnectionUi.Connected,
    onEvent: (MainEvent) -> Unit,
    onExplainLight: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        // The bar below draws the status-bar inset itself; the app's root owns the bottom.
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Column {
                ConnectionBar(
                    connection,
                    onShareLog = { onEvent(MainEvent.ShareLog) },
                    onDisconnect = { onEvent(MainEvent.Disconnect) },
                )
                PrimaryTabRow(selectedTabIndex = Tabs.indexOfFirst { it.tab == state.tab }) {
                    Tabs.forEach { spec ->
                        Tab(
                            selected = state.tab == spec.tab,
                            onClick = { onEvent(MainEvent.SelectTab(spec.tab)) },
                        ) {
                            TabContent(spec)
                        }
                    }
                }
                // Visible on every tab: a scan makes live values update more slowly.
                state.scan.progress?.let { ScanProgressBar(it) }
                RecordingPausedBar(state.recording)
            }
        },
    ) { padding ->
        val contentModifier = Modifier.padding(padding)
        when (state.tab) {
            MainTab.LIVE -> {
                LiveScreen(state, onEvent, contentModifier)
            }

            MainTab.FUEL -> {
                FuelTab(state, onEvent, contentModifier)
            }

            MainTab.DTC -> {
                DtcContent(
                    state.dtc,
                    state.showClearConfirm,
                    onEvent,
                    contentModifier,
                    state.history.checks,
                    onExplainLight,
                )
            }

            MainTab.SCAN -> {
                ScanTab(state, onEvent, contentModifier)
            }
        }
    }
}

/**
 * Four tabs leave little room on a phone, so the label gets the space that a standard tab keeps empty at its sides, and
 * a long word such as "Fehlercodes" is hyphenated instead of cut anywhere.
 */
@Composable
private fun TabContent(spec: TabSpec) {
    Column(
        modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Icon(painterResource(spec.icon), contentDescription = null)
        Text(
            stringResource(spec.label),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleSmall.copy(hyphens = Hyphens.Auto),
        )
    }
}

@Composable
private fun FuelTab(
    state: MainUiState,
    onEvent: (MainEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    FuelScreen(state.fuel, { onEvent(MainEvent.Fuel(it)) }, modifier) {
        SavedTripsCard(state.history.trips) { onEvent(MainEvent.History(it)) }
    }
}

@Composable
private fun ScanTab(
    state: MainUiState,
    onEvent: (MainEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    ScanContent(
        state = state.scan,
        isConnected = true,
        onEvent = { onEvent(MainEvent.Scan(it)) },
        modifier = modifier,
        footer = { EvapTestCard(state.showEvapConfirm, onEvent) },
    )
}

/** Always-visible connection status, so the user knows the data is live. */
@Composable
private fun ConnectionBar(
    connection: ConnectionUi.Connected,
    onShareLog: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier =
                Modifier
                    // Top and sides: in landscape the navigation bar or a camera cutout can sit at either side.
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    ).padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            val icon =
                when (connection.link) {
                    LinkKind.DEMO -> R.drawable.ic_car
                    LinkKind.BLUETOOTH -> R.drawable.ic_bluetooth
                    LinkKind.WIFI -> R.drawable.ic_wifi
                }
            Icon(painterResource(icon), contentDescription = null)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text =
                        stringResource(
                            R.string.status_connected,
                            connection.adapterName ?: stringResource(R.string.demo_adapter_name),
                        ),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.status_protocol, connection.protocolName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onShareLog) {
                Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.share_log))
            }
            OutlinedButton(onClick = onDisconnect) { Text(stringResource(R.string.disconnect)) }
        }
    }
}

/** Hands a saved file to the system share sheet once, then reports it handled. */
@Composable
private fun ShareEffect(
    request: ShareRequest?,
    onHandled: () -> Unit,
) {
    val context = LocalContext.current
    val chooserTitle = stringResource(R.string.app_name)
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        try {
            context.startActivity(FileLogStore.shareIntent(request.uri, request.mimeType, chooserTitle))
        } catch (ignored: ActivityNotFoundException) {
            // No app can receive it; nothing else to do.
        }
        onHandled()
    }
}
