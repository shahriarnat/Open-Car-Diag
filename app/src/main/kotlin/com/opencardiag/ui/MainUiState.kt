package com.opencardiag.ui

import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.obd.FreezeFrame
import com.opencardiag.core.obd.obd.MonitorReadiness
import com.opencardiag.data.AdapterAvailability
import com.opencardiag.data.ConnectionSource
import com.opencardiag.ui.car.CarChoice
import com.opencardiag.ui.fuel.FuelEvent
import com.opencardiag.ui.fuel.FuelUiState
import com.opencardiag.ui.history.HistoryEvent
import com.opencardiag.ui.history.HistoryUiState
import com.opencardiag.ui.history.RecordingUiState
import com.opencardiag.ui.scan.ScanEvent
import com.opencardiag.ui.scan.ScanUiState

enum class ConnectStep { ADAPTER, INIT, SEARCH }

/** How the phone reaches the car, for the status icon. */
enum class LinkKind { DEMO, BLUETOOTH, WIFI }

enum class ConnectFailure { BLUETOOTH, WIFI, ADAPTER_NO_ANSWER, NO_ECU, LINK_LOST }

sealed interface ConnectionUi {
    data object Disconnected : ConnectionUi

    data class Connecting(
        val step: ConnectStep,
    ) : ConnectionUi

    /** @param adapterName null for the demo vehicle. */
    data class Connected(
        val adapterName: String?,
        val protocolName: String,
        val link: LinkKind,
    ) : ConnectionUi

    data class Failed(
        val reason: ConnectFailure,
    ) : ConnectionUi
}

enum class MainTab { LIVE, FUEL, DTC, SCAN }

/** One dashboard tile. [key] is the core `PidDefinition.key`; [value] is null until the first answer. */
data class LiveItem(
    val key: String,
    val unit: String,
    val value: Double?,
)

/** The chart sheet for one live value. [samples] cover the last [windowMs], oldest first. */
data class LiveChartUi(
    val key: String,
    val unit: String,
    val windowMs: Long,
    val samples: List<Sample>,
)

/** One row of the dashboard editor, in dashboard order. */
data class TileChoice(
    val key: String,
    val visible: Boolean,
)

/** Mode 02 frame 0: engine values when [cause] was set. [values] reuse the dashboard tile model. */
data class FreezeFrameUi(
    val cause: DtcCode?,
    val values: List<LiveItem>,
)

fun FreezeFrame.toUi(): FreezeFrameUi =
    FreezeFrameUi(cause, values.map { LiveItem(it.definition.key, it.definition.unit, it.value) })

data class DtcUiState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val readFailed: Boolean = false,
    val stored: List<DtcCode> = emptyList(),
    val pending: List<DtcCode> = emptyList(),
    /** Mode 0A; only CAN cars built from about 2010 have it. */
    val permanent: List<DtcCode> = emptyList(),
    val milOn: Boolean? = null,
    val vin: String? = null,
    /** Null when no frame is stored, the ECU has no mode 02, or reading it failed: the codes still show. */
    val freezeFrame: FreezeFrameUi? = null,
    /** Readiness monitors the ECU supports; empty when it reports none or PID 01 couldn't be read. */
    val readiness: List<MonitorReadiness> = emptyList(),
    val diesel: Boolean = false,
    /** Kinds of codes that couldn't be read or that the car doesn't have: their empty list doesn't mean "none". */
    val unread: Set<DtcKind> = emptySet(),
    /** The part of [unread] worth telling: the car should have answered. */
    val failed: Set<DtcKind> = emptySet(),
)

/** A saved file waiting for the system share sheet. */
data class ShareRequest(
    val uri: String,
    val mimeType: String,
)

enum class UserMessage {
    CODES_CLEARED,
    CLEAR_FAILED,
    CLEAR_NOT_SUPPORTED,
    SAVE_FAILED,
    SCAN_SAVED,
    SCAN_UNREADABLE,
    EVAP_STARTED,
    EVAP_FAILED,
    EVAP_NOT_SUPPORTED,
    RECORDING_SAVED,
    HISTORY_UNREADABLE,
}

data class MainUiState(
    val availability: AdapterAvailability,
    val ecuProfileId: String? = null,
    /** The car the user named in the picker; null = detect automatically. */
    val car: CarChoice? = null,
    val connection: ConnectionUi = ConnectionUi.Disconnected,
    val tab: MainTab = MainTab.LIVE,
    val live: List<LiveItem> = emptyList(),
    val chart: LiveChartUi? = null,
    /** Every value this car supports, for the dashboard editor; hidden ones included. */
    val tileChoices: List<TileChoice> = emptyList(),
    val showTileEditor: Boolean = false,
    val dtc: DtcUiState = DtcUiState(),
    val showClearConfirm: Boolean = false,
    val showEvapConfirm: Boolean = false,
    val fuel: FuelUiState = FuelUiState(),
    val scan: ScanUiState = ScanUiState(),
    val history: HistoryUiState = HistoryUiState(),
    val recording: RecordingUiState = RecordingUiState(),
    val message: UserMessage? = null,
    /** True once a connection was attempted: its raw adapter log can be shared, also after a failure. */
    val canShareLog: Boolean = false,
    /** One-shot: a saved log or report for the share sheet; the UI answers with [MainEvent.ShareHandled]. */
    val share: ShareRequest? = null,
) {
    val isBusy: Boolean get() = connection is ConnectionUi.Connecting

    /** The picked car; its ECU profile, if any, replaces the chosen one. */
    fun withCar(choice: CarChoice?): MainUiState = copy(car = choice, ecuProfileId = choice?.ecuProfileId)
}

sealed interface MainEvent {
    data object RefreshAdapters : MainEvent

    data class SelectEcu(
        val profileId: String?,
    ) : MainEvent

    /** A car from the picker; null = detect automatically. Its ECU profile, if any, replaces the chosen one. */
    data class SelectCar(
        val choice: CarChoice?,
    ) : MainEvent

    data class Connect(
        val source: ConnectionSource,
    ) : MainEvent

    /** Connects again to the last source after a failure. */
    data object Retry : MainEvent

    data object Disconnect : MainEvent

    data class SelectTab(
        val tab: MainTab,
    ) : MainEvent

    /** Sent by the live screen while it is visible; polling runs only then. */
    data class SetLiveActive(
        val active: Boolean,
    ) : MainEvent

    /** Opens the chart of one live value; while it is open only that value is polled, so the chart is smooth. */
    data class OpenChart(
        val key: String,
    ) : MainEvent

    data object CloseChart : MainEvent

    data object OpenTileEditor : MainEvent

    data object CloseTileEditor : MainEvent

    data class ToggleTile(
        val key: String,
    ) : MainEvent

    data class MoveTile(
        val key: String,
        val up: Boolean,
    ) : MainEvent

    data object ResetTiles : MainEvent

    data object ReadDtcs : MainEvent

    data object RequestClear : MainEvent

    data object ConfirmClear : MainEvent

    data object DismissClear : MainEvent

    data object RequestEvapTest : MainEvent

    data object ConfirmEvapTest : MainEvent

    data object DismissEvapTest : MainEvent

    data class Fuel(
        val event: FuelEvent,
    ) : MainEvent

    data class Scan(
        val event: ScanEvent,
    ) : MainEvent

    data class History(
        val event: HistoryEvent,
    ) : MainEvent

    /** Writes the dashboard's values to a file while the live page is open. */
    data object StartRecording : MainEvent

    data object StopRecording : MainEvent

    data object MessageShown : MainEvent

    /** Saves the raw adapter log of the last connection and opens the share sheet. */
    data object ShareLog : MainEvent

    /** Builds a PDF of the trouble codes, readiness and freeze frame and opens the share sheet. */
    data object ShareReport : MainEvent

    data object ShareHandled : MainEvent
}
