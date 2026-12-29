package com.opencardiag.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.ObdResult
import com.opencardiag.core.obd.capture.CaptureSummary
import com.opencardiag.core.obd.elm.ElmResponse
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.log.TrafficLog
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.obd.PidDefinition
import com.opencardiag.core.obd.obd.Pids
import com.opencardiag.core.obd.transport.ObdTransport
import com.opencardiag.core.obd.transport.TransportClosedException
import com.opencardiag.core.obd.vehicle.IranianEcuCatalog
import com.opencardiag.core.obd.vehicle.ProtocolAttempt
import com.opencardiag.data.ConnectionSource
import com.opencardiag.data.DashboardLayout
import com.opencardiag.data.DashboardSettings
import com.opencardiag.data.FuelSettings
import com.opencardiag.data.HistoryCar
import com.opencardiag.data.LogStore
import com.opencardiag.data.SavedTrip
import com.opencardiag.data.TransportFactory
import com.opencardiag.data.adapterName
import com.opencardiag.report.ReportStore
import com.opencardiag.report.reportOrThrow
import com.opencardiag.ui.fuel.FuelController
import com.opencardiag.ui.fuel.FuelHost
import com.opencardiag.ui.fuel.FuelUiState
import com.opencardiag.ui.history.HistoryController
import com.opencardiag.ui.history.HistoryDependencies
import com.opencardiag.ui.history.HistoryHost
import com.opencardiag.ui.history.HistoryUiState
import com.opencardiag.ui.history.RecordingController
import com.opencardiag.ui.history.RecordingHost
import com.opencardiag.ui.history.RecordingUiState
import com.opencardiag.ui.scan.ScanController
import com.opencardiag.ui.scan.ScanDependencies
import com.opencardiag.ui.scan.ScanHost
import com.opencardiag.ui.scan.ScanTarget
import com.opencardiag.ui.scan.ScanUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Owns the single adapter connection and drives the connect, live-data and trouble-code screens.
 *
 * @param externalScope application-lifetime scope, used only to close the link after this ViewModel is cleared.
 * @param clock monotonic milliseconds, for the live chart's time axis.
 * @param wallClock epoch milliseconds, for the report date.
 */
class MainViewModel(
    private val transportFactory: TransportFactory,
    private val dashboardSettings: DashboardSettings,
    private val logStore: LogStore,
    private val reportStore: ReportStore,
    scanDependencies: ScanDependencies,
    fuelSettings: FuelSettings,
    historyDependencies: HistoryDependencies,
    private val externalScope: CoroutineScope,
    private val clock: () -> Long,
    private val wallClock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val state = MutableStateFlow(MainUiState(availability = transportFactory.availability()))
    val uiState: StateFlow<MainUiState> = state.asStateFlow()

    private var transport: ObdTransport? = null
    private var client: ObdClient? = null

    /** Dashboard values this car supports, in default order. */
    private var supportedPids: List<PidDefinition> = emptyList()

    /** The values shown on the dashboard, in the user's order. Hidden ones aren't polled: K-Line is slow. */
    private var livePids: List<PidDefinition> = emptyList()
    private var layout = DashboardLayout()
    private val liveHistory = LiveHistory()
    private var connectJob: Job? = null
    private var liveJob: Job? = null
    private var liveRequested = false
    private var lastSource: ConnectionSource? = null

    /** The connected kind of car, for the history. */
    private var car: HistoryCar? = null

    /** The ECU lacks PID 0x42, so the voltage tile shows the adapter's own `ATRV` reading. */
    private var voltageFromAdapter = false

    /** Raw traffic of the latest connection attempt. Kept after a failure or disconnect; replaced on connect. */
    private var log = TrafficLog(clock)

    private val history =
        HistoryController(
            viewModelScope,
            externalScope,
            historyDependencies,
            object : HistoryHost {
                override fun updateHistory(change: (HistoryUiState) -> HistoryUiState) =
                    state.update { it.copy(history = change(it.history)) }

                override fun showMessage(message: UserMessage) = state.update { it.copy(message = message) }

                override fun shareRecording(uri: suspend () -> String) = share(MIME_CSV, uri)
            },
            wallClock,
        )

    private val recording =
        RecordingController(
            externalScope,
            historyDependencies.recordings,
            object : RecordingHost {
                override fun updateRecording(change: (RecordingUiState) -> RecordingUiState) =
                    state.update { it.copy(recording = change(it.recording)) }

                override fun onRecordingEnded(message: UserMessage) {
                    state.update { it.copy(message = message) }
                    history.refreshRecordings()
                }
            },
            clock,
            wallClock,
        )

    private val scan =
        ScanController(
            viewModelScope,
            scanDependencies,
            object : ScanHost {
                override fun updateScan(change: (ScanUiState) -> ScanUiState) =
                    state.update { it.copy(scan = change(it.scan)) }

                override fun showMessage(message: UserMessage) = state.update { it.copy(message = message) }

                override suspend fun awaitTurn() {
                    state.first { !it.dtc.loading }
                }

                override fun shareCapture(uri: suspend () -> String) = share(MIME_JSON, uri)

                override fun onScanned(
                    car: HistoryCar,
                    summary: CaptureSummary,
                ) = history.onScanned(car, summary)
            },
            clock,
            wallClock,
        )

    private val fuel =
        FuelController(
            viewModelScope,
            fuelSettings,
            object : FuelHost {
                override fun updateFuel(change: (FuelUiState) -> FuelUiState) =
                    state.update { it.copy(fuel = change(it.fuel)) }

                override suspend fun onLinkLost() = fail(ConnectFailure.LINK_LOST)

                override fun saveTrip(trip: SavedTrip) = history.saveTrip(trip)

                override fun discardTrip(startedAt: Long) = history.discardTrip(startedAt)
            },
            clock,
            wallClock,
        )

    init {
        viewModelScope.launch {
            dashboardSettings.layout.collect {
                layout = it
                applyLayout()
            }
        }
    }

    fun onEvent(event: MainEvent) {
        when (event) {
            MainEvent.RefreshAdapters -> state.update { it.copy(availability = transportFactory.availability()) }
            is MainEvent.SelectEcu -> state.update { it.copy(ecuProfileId = event.profileId, car = null) }
            is MainEvent.SelectCar -> state.update { it.withCar(event.choice) }
            is MainEvent.Connect -> connect(event.source)
            MainEvent.Retry -> lastSource?.let(::connect)
            MainEvent.Disconnect -> disconnect()
            is MainEvent.SelectTab -> selectTab(event.tab)
            is MainEvent.SetLiveActive -> setLiveActive(event.active)
            is MainEvent.OpenChart -> state.update { it.copy(chart = liveHistory.chart(it.live, event.key)) }
            MainEvent.CloseChart -> state.update { it.copy(chart = null) }
            MainEvent.OpenTileEditor -> state.update { it.copy(showTileEditor = true) }
            MainEvent.CloseTileEditor -> state.update { it.copy(showTileEditor = false) }
            is MainEvent.ToggleTile -> saveLayout(layout.toggle(event.key, OPTIONAL_KEYS))
            is MainEvent.MoveTile -> saveLayout(layout.move(event.key, event.up, supportedPids.map { it.key }))
            MainEvent.ResetTiles -> saveLayout(DashboardLayout())
            MainEvent.ReadDtcs -> readDtcs()
            MainEvent.RequestClear -> state.update { it.copy(showClearConfirm = client != null) }
            MainEvent.ConfirmClear -> runConfirmed(ConfirmedAction.CLEAR_CODES)
            MainEvent.DismissClear -> state.update { it.copy(showClearConfirm = false) }
            MainEvent.RequestEvapTest -> state.update { it.copy(showEvapConfirm = client != null) }
            MainEvent.ConfirmEvapTest -> runConfirmed(ConfirmedAction.EVAP_TEST)
            MainEvent.DismissEvapTest -> state.update { it.copy(showEvapConfirm = false) }
            is MainEvent.Fuel -> fuel.onEvent(event.event)
            is MainEvent.Scan -> scan.onEvent(event.event)
            is MainEvent.History -> history.onEvent(event.event)
            MainEvent.StartRecording -> recording.start(livePids)
            MainEvent.StopRecording -> recording.stop()
            MainEvent.MessageShown -> state.update { it.copy(message = null) }
            MainEvent.ShareLog -> share(MIME_TEXT) { logStore.save(log, sourceKind(lastSource)) }
            MainEvent.ShareReport -> share(MIME_PDF) { reportStore.save(state.value.reportOrThrow(wallClock())) }
            MainEvent.ShareHandled -> state.update { it.copy(share = null) }
        }
    }

    private fun connect(source: ConnectionSource) {
        if (connectJob?.isActive == true) return
        lastSource = source
        connectJob =
            viewModelScope.launch {
                closeLink()
                log = TrafficLog(clock)
                log.note("source ${sourceKind(source)}")
                state.update {
                    it.copy(
                        connection = ConnectionUi.Connecting(ConnectStep.ADAPTER),
                        tab = MainTab.LIVE,
                        dtc = DtcUiState(),
                        canShareLog = true,
                    )
                }
                val opened =
                    try {
                        transportFactory.open(source)
                    } catch (e: IOException) {
                        log.note("opening the link failed: ${e.javaClass.simpleName}")
                        fail(if (source is ConnectionSource.Wifi) ConnectFailure.WIFI else ConnectFailure.BLUETOOTH)
                        return@launch
                    }
                transport = opened
                try {
                    establish(opened, source)
                } catch (e: TransportClosedException) {
                    fail(ConnectFailure.LINK_LOST)
                }
            }
    }

    private suspend fun establish(
        opened: ObdTransport,
        source: ConnectionSource,
    ) {
        val session = ElmSession(opened, listener = log)
        state.update { it.copy(connection = ConnectionUi.Connecting(ConnectStep.INIT)) }
        if (session.initialize() == null) {
            fail(ConnectFailure.ADAPTER_NO_ANSWER)
            return
        }

        state.update { it.copy(connection = ConnectionUi.Connecting(ConnectStep.SEARCH)) }
        val obd = ObdClient(session)
        val chosen =
            state.value.ecuProfileId
                ?.let(IranianEcuCatalog::byId)
                ?.let(ProtocolAttempt::from)
        val attempts = (listOfNotNull(chosen) + IranianEcuCatalog.fallbackOrder).distinct()
        val link = obd.connect(attempts)
        if (link == null) {
            fail(ConnectFailure.NO_ECU)
            return
        }

        client = obd
        log.markConnected()
        // Most older K-Line ECUs lack PID 0x42; the adapter can still measure battery voltage itself.
        voltageFromAdapter =
            Pids.MODULE_VOLTAGE.pid !in link.supportedPids && obd.readAdapterVoltage() is ObdResult.Success
        val available = if (voltageFromAdapter) link.supportedPids + Pids.MODULE_VOLTAGE.pid else link.supportedPids
        supportedPids = (DASHBOARD_PIDS + OPTIONAL_PIDS).filter { it.pid in available }
        state.update {
            it.copy(
                connection =
                    ConnectionUi.Connected(
                        adapterName = source.adapterName,
                        link = linkKind(source),
                        protocolName = link.protocol.displayName,
                    ),
            )
        }
        applyLayout()
        val target = ScanTarget(session, link, sourceKind(source), state.value.car, state.value.ecuProfileId)
        scan.onConnected(target)
        car = target.historyCar
        fuel.onConnected(obd, target.historyCar)
    }

    /** Rebuilds the dashboard from [supportedPids] and [layout], keeping the values already read. */
    private fun applyLayout() {
        val byKey = supportedPids.associateBy { it.key }
        val available = supportedPids.map { it.key }
        livePids = layout.visible(available, OPTIONAL_KEYS).mapNotNull(byKey::get)
        state.update { s ->
            val known = s.live.associateBy { it.key }
            s.copy(
                live = livePids.map { known[it.key] ?: LiveItem(it.key, it.unit, null) },
                tileChoices =
                    layout.arrange(available).map { TileChoice(it, layout.isVisible(it, OPTIONAL_KEYS)) },
            )
        }
        if (liveRequested) startLive()
    }

    /** Applies at once for a responsive editor, then persists; the settings flow re-emits the same layout. */
    private fun saveLayout(newLayout: DashboardLayout) {
        layout = newLayout
        applyLayout()
        viewModelScope.launch { dashboardSettings.save(newLayout) }
    }

    private fun selectTab(tab: MainTab) {
        state.update { it.copy(tab = tab) }
        if (tab == MainTab.DTC && !state.value.dtc.loaded) readDtcs()
    }

    private fun setLiveActive(active: Boolean) {
        liveRequested = active
        recording.setPaused(!active)
        if (active) startLive() else liveJob?.cancel()
    }

    private fun startLive() {
        val obd = client ?: return
        if (liveJob?.isActive == true || livePids.isEmpty()) return
        liveJob =
            viewModelScope.launch {
                var timeouts = 0
                try {
                    while (isActive) {
                        // A recording needs every value, so an open chart is then less smooth.
                        val chartKey =
                            state.value.chart
                                ?.key
                                .takeUnless { recording.isRecording }
                        val cycle = livePids.filter { it.key == chartKey }.ifEmpty { livePids }
                        val round = mutableMapOf<String, Double>()
                        // One request per PID, even when its answer fills several tiles.
                        for (tiles in cycle.groupBy { it.pid }.values) {
                            val fromAdapter = voltageFromAdapter && tiles.first() == Pids.MODULE_VOLTAGE
                            val result = obd.readTiles(tiles, fromAdapter)
                            val values = (result as? ObdResult.Success)?.value.orEmpty()
                            tiles.forEach { record(it.key, values[it.key]) }
                            round += values
                            // The adapter answers ATRV even when the car is gone: only ECU answers prove the link.
                            if (result is ObdResult.Success) {
                                if (!fromAdapter) timeouts = 0
                            } else if (result is ObdResult.Failure && result.response == ElmResponse.Timeout) {
                                timeouts++
                                if (timeouts >= MAX_CONSECUTIVE_TIMEOUTS) {
                                    fail(ConnectFailure.LINK_LOST)
                                    return@launch
                                }
                            }
                        }
                        recording.add(round)
                        delay(LIVE_CYCLE_PAUSE_MS)
                    }
                } catch (e: TransportClosedException) {
                    fail(ConnectFailure.LINK_LOST)
                }
            }
    }

    /** A null [value] (no answer) is kept in the history as a gap; the tile keeps its last value. */
    private fun record(
        key: String,
        value: Double?,
    ) {
        liveHistory.add(key, clock(), value)
        state.update { s ->
            s.copy(
                live = if (value == null) s.live else s.live.map { if (it.key == key) it.copy(value = value) else it },
                chart = if (s.chart?.key == key) s.chart.copy(samples = liveHistory.samples(key)) else s.chart,
            )
        }
    }

    private fun readDtcs() {
        val obd = client ?: return
        if (state.value.dtc.loading) return
        viewModelScope.launch {
            state.update { it.copy(dtc = it.dtc.copy(loading = true, readFailed = false)) }
            try {
                val stored = obd.readDtcs(DtcKind.STORED)
                if (stored !is ObdResult.Success) {
                    state.update { it.copy(dtc = it.dtc.copy(loading = false, readFailed = true)) }
                    return@launch
                }
                val pendingAnswer = obd.readDtcs(DtcKind.PENDING) as? ObdResult.Success
                val pending = pendingAnswer?.value.orEmpty()
                // Permanent codes came with CAN; asking older cars only costs seconds.
                val hasPermanent = obd.link?.protocol?.isCan == true
                val permanent = if (hasPermanent) obd.readDtcs(DtcKind.PERMANENT) as? ObdResult.Success else null
                val monitors = (obd.readMonitorStatus() as? ObdResult.Success)?.value
                val vin = state.value.dtc.vin ?: (obd.readVin() as? ObdResult.Success)?.value
                // Without codes there is no frame; skipping it saves several slow K-Line requests.
                val frame =
                    if (stored.value.isEmpty() &&
                        pending.isEmpty()
                    ) {
                        null
                    } else {
                        (obd.readFreezeFrame() as? ObdResult.Success)?.value
                    }
                val unread =
                    setOfNotNull(
                        DtcKind.PENDING.takeIf { pendingAnswer == null },
                        DtcKind.PERMANENT.takeIf { permanent == null },
                    )
                val read =
                    DtcUiState(
                        loaded = true,
                        stored = stored.value,
                        pending = pending - stored.value.toSet(),
                        permanent = permanent?.value.orEmpty(),
                        milOn = monitors?.milOn,
                        readiness = monitors?.monitors.orEmpty(),
                        diesel = monitors?.compressionIgnition == true,
                        vin = vin,
                        freezeFrame = frame?.toUi(),
                        unread = unread,
                        failed = if (hasPermanent) unread else unread - DtcKind.PERMANENT,
                    )
                state.update { it.copy(dtc = read) }
                history.onCodesRead(car, read)
            } catch (e: TransportClosedException) {
                fail(ConnectFailure.LINK_LOST)
            }
        }
    }

    /** The only two things this app makes a car do; both come from a confirmation dialog, never from a scan. */
    private fun runConfirmed(action: ConfirmedAction) {
        state.update { it.copy(showClearConfirm = false, showEvapConfirm = false) }
        val obd = client ?: return
        viewModelScope.launch {
            try {
                val message = obd.run(action)
                state.update { it.copy(message = message) }
                if (message == UserMessage.CODES_CLEARED) history.onCodesCleared(car)
                if (action == ConfirmedAction.CLEAR_CODES) {
                    state.update { it.copy(dtc = it.dtc.copy(loaded = false)) }
                    readDtcs()
                }
            } catch (e: TransportClosedException) {
                fail(ConnectFailure.LINK_LOST)
            }
        }
    }

    private fun disconnect() {
        connectJob?.cancel()
        viewModelScope.launch {
            closeLink()
            log.note("disconnected by the user")
            state.update { it.copy(connection = ConnectionUi.Disconnected, dtc = DtcUiState()) }
        }
    }

    /** Saves on the store's dispatcher; the UI opens the share sheet when [MainUiState.share] is set. */
    private fun share(
        mimeType: String,
        save: suspend () -> String,
    ) {
        viewModelScope.launch {
            val uri =
                try {
                    save()
                } catch (e: IOException) {
                    null
                }
            state.update {
                if (uri ==
                    null
                ) {
                    it.copy(message = UserMessage.SAVE_FAILED)
                } else {
                    it.copy(share = ShareRequest(uri, mimeType))
                }
            }
        }
    }

    private suspend fun fail(reason: ConnectFailure) {
        log.note("connection failed: $reason")
        closeLink()
        state.update { it.copy(connection = ConnectionUi.Failed(reason)) }
    }

    /**
     * Closes the link first and cancels live polling last, so this also works when called from the polling
     * coroutine itself. Also clears everything that belonged to the car.
     */
    private suspend fun closeLink() {
        val open = transport
        transport = null
        client = null
        supportedPids = emptyList()
        voltageFromAdapter = false
        livePids = emptyList()
        liveHistory.clear()
        state.update {
            it.copy(live = emptyList(), chart = null, tileChoices = emptyList(), showTileEditor = false)
        }
        recording.stop()
        open?.close()
        scan.onDisconnected()
        fuel.onDisconnected()
        car = null
        liveJob?.cancel()
        liveJob = null
    }

    override fun onCleared() {
        recording.stop()
        fuel.onDisconnected()
        val open = transport ?: return
        transport = null
        externalScope.launch { open.close() }
    }

    companion object {
        const val LIVE_CYCLE_PAUSE_MS = 250L
        const val MIME_TEXT = "text/plain"
        const val MIME_PDF = "application/pdf"
        const val MIME_JSON = "application/json"
        const val MIME_CSV = "text/csv"
        const val MAX_CONSECUTIVE_TIMEOUTS = 3

        /** Default dashboard order: most glanceable first. Only the PIDs the car reports are shown. */
        val DASHBOARD_PIDS: List<PidDefinition> =
            listOf(
                Pids.ENGINE_RPM,
                Pids.VEHICLE_SPEED,
                Pids.COOLANT_TEMP,
                Pids.MODULE_VOLTAGE,
                Pids.ENGINE_LOAD,
                Pids.THROTTLE,
                Pids.INTAKE_AIR_TEMP,
                Pids.INTAKE_MAP,
                Pids.TIMING_ADVANCE,
                Pids.SHORT_FUEL_TRIM_1,
                Pids.LONG_FUEL_TRIM_1,
                Pids.MAF,
                Pids.O2_B1S1_VOLTAGE,
                Pids.FUEL_LEVEL,
                Pids.OIL_TEMP,
                Pids.AMBIENT_TEMP,
                Pids.BAROMETRIC,
                Pids.RUN_TIME,
            )

        /** Everything else the app can decode: offered in the dashboard editor, but hidden until switched on. */
        val OPTIONAL_PIDS: List<PidDefinition> = Pids.all - DASHBOARD_PIDS.toSet()
        private val OPTIONAL_KEYS = OPTIONAL_PIDS.map { it.key }.toSet()
    }
}

private enum class ConfirmedAction { CLEAR_CODES, EVAP_TEST }

private suspend fun ObdClient.run(action: ConfirmedAction): UserMessage =
    when (action) {
        ConfirmedAction.CLEAR_CODES -> {
            when (clearDtcs()) {
                is ObdResult.Success -> UserMessage.CODES_CLEARED
                ObdResult.NotSupported -> UserMessage.CLEAR_NOT_SUPPORTED
                is ObdResult.Failure -> UserMessage.CLEAR_FAILED
            }
        }

        ConfirmedAction.EVAP_TEST -> {
            when (startEvapLeakTest()) {
                is ObdResult.Success -> UserMessage.EVAP_STARTED
                ObdResult.NotSupported -> UserMessage.EVAP_NOT_SUPPORTED
                is ObdResult.Failure -> UserMessage.EVAP_FAILED
            }
        }
    }

/** The kind of source only: the log never names the adapter or its address. */
private fun sourceKind(
    source: ConnectionSource?,
): String =
    when (source) {
        is ConnectionSource.Bluetooth -> "bluetooth"
        is ConnectionSource.Wifi -> "wifi"
        else -> "demo"
    }

/** Values by tile key. All [tiles] show parts of the same PID; [fromAdapter] is the voltage the adapter measures. */
private suspend fun ObdClient.readTiles(
    tiles: List<PidDefinition>,
    fromAdapter: Boolean,
): ObdResult<Map<String, Double>> {
    if (fromAdapter) return readAdapterVoltage().map { volts -> tiles.associate { it.key to volts } }
    return readPids(tiles).map { values -> values.associate { it.definition.key to it.value } }
}

private fun <T, R> ObdResult<T>.map(transform: (T) -> R): ObdResult<R> =
    when (this) {
        is ObdResult.Success -> ObdResult.Success(transform(value))
        ObdResult.NotSupported -> ObdResult.NotSupported
        is ObdResult.Failure -> this
    }

private fun linkKind(source: ConnectionSource): LinkKind =
    when (source) {
        ConnectionSource.Demo -> LinkKind.DEMO
        is ConnectionSource.Bluetooth -> LinkKind.BLUETOOTH
        is ConnectionSource.Wifi -> LinkKind.WIFI
    }
