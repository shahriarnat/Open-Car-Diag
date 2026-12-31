package com.opencardiag.ui.scan

import com.opencardiag.core.obd.EcuLink
import com.opencardiag.core.obd.capture.CaptureInfo
import com.opencardiag.core.obd.capture.CaptureSummary
import com.opencardiag.core.obd.capture.ScanComparison
import com.opencardiag.core.obd.capture.ScanProgress
import com.opencardiag.core.obd.capture.ScanStep
import com.opencardiag.core.obd.capture.VehicleCapture
import com.opencardiag.core.obd.capture.VehicleScanner
import com.opencardiag.core.obd.capture.summarize
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.transport.TransportClosedException
import com.opencardiag.data.CaptureStore
import com.opencardiag.data.HistoryCar
import com.opencardiag.data.SavedCapture
import com.opencardiag.data.ScanOptions
import com.opencardiag.data.ScanSettings
import com.opencardiag.ui.UserMessage
import com.opencardiag.ui.car.CarChoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant

/** A scan being shown: the one just made, or a saved one the user opened. */
data class ScanResult(
    val fileName: String?,
    val complete: Boolean,
    val controlUnits: Int,
    val summary: CaptureSummary,
)

data class ScanUiState(
    /** Null when no scan is running. */
    val progress: ScanProgress? = null,
    val result: ScanResult? = null,
    val saved: List<SavedCapture> = emptyList(),
    val options: ScanOptions = ScanOptions(),
    /** The file waiting for the user to confirm its deletion. */
    val confirmDelete: String? = null,
    /** The scans picked so far for a comparison; null when none is being made. */
    val picked: List<String>? = null,
    val comparison: ScanComparison? = null,
) {
    val isRunning: Boolean get() = progress != null
}

/** 0–1 over all steps. Steps differ in length, so this only ever moves forward, not evenly. */
val ScanProgress.fraction: Float
    get() = (step.ordinal + done.toFloat() / total.coerceAtLeast(1)) / ScanStep.entries.size

sealed interface ScanEvent {
    data object Start : ScanEvent

    /** Keeps what was read until now. */
    data object Stop : ScanEvent

    data class Open(
        val name: String,
    ) : ScanEvent

    data class Share(
        val name: String,
    ) : ScanEvent

    data class RequestDelete(
        val name: String,
    ) : ScanEvent

    data object ConfirmDelete : ScanEvent

    data object DismissDelete : ScanEvent

    /** Lets the user pick two saved scans, or stops that. */
    data class SetPicking(
        val picking: Boolean,
    ) : ScanEvent

    /** Picks a scan, or drops it again; the second one starts the comparison. */
    data class Pick(
        val name: String,
    ) : ScanEvent

    data object CloseComparison : ScanEvent

    data class SetOptions(
        val options: ScanOptions,
    ) : ScanEvent
}

/** Everything the scan needs from outside. */
class ScanDependencies(
    val store: CaptureStore,
    val settings: ScanSettings,
    val appVersion: String,
)

/** What the scan tells the screen that owns it. */
interface ScanHost {
    fun updateScan(change: (ScanUiState) -> ScanUiState)

    fun showMessage(message: UserMessage)

    /** Suspends while the user waits for trouble codes: with a scan in between, a slow car would take a minute. */
    suspend fun awaitTurn()

    /** Opens the share sheet for the URI that [uri] returns. */
    fun shareCapture(uri: suspend () -> String)

    /** A scan has ended and found something. */
    fun onScanned(
        car: HistoryCar,
        summary: CaptureSummary,
    )
}

/** The connected car. @param source `bluetooth`, `wifi` or `demo`. */
class ScanTarget(
    val session: ElmSession,
    val link: EcuLink,
    val source: String,
    val car: CarChoice?,
    val ecuProfileId: String?,
) {
    /**
     * The kind of car: how it is reached, what it supports and what the user called it. Deliberately without the VIN,
     * so no list of cars the phone has seen is kept.
     */
    val fingerprint: String =
        listOf(link.protocol.name, link.header, link.supportedPids.sorted().hashCode(), car?.brandId, car?.modelId)
            .joinToString("/")

    /** A real car must not inherit what belongs to the demo car, even if both report the same sensors. */
    val historyCar: HistoryCar =
        (source == DEMO_SOURCE).let { isDemo ->
            HistoryCar(if (isDemo) "demo/$fingerprint" else fingerprint, car?.brandId, car?.modelId, isDemo)
        }
}

private const val DEMO_SOURCE = "demo"

/** Runs full vehicle scans on the connection owned by [host], and manages the saved ones. */
class ScanController(
    private val scope: CoroutineScope,
    private val dependencies: ScanDependencies,
    private val host: ScanHost,
    private val clock: () -> Long,
    private val wallClock: () -> Long,
) {
    private val store get() = dependencies.store
    private val settings get() = dependencies.settings
    private var target: ScanTarget? = null
    private var job: Job? = null
    private var pendingDelete: String? = null
    private var picked: List<String>? = null

    init {
        scope.launch { refresh() }
        scope.launch { settings.options.collect { options -> host.updateScan { it.copy(options = options) } } }
    }

    fun onEvent(event: ScanEvent) {
        when (event) {
            ScanEvent.Start -> start()
            ScanEvent.Stop -> job?.cancel()
            is ScanEvent.Open -> open(event.name)
            is ScanEvent.Share -> host.shareCapture { store.uri(event.name) }
            is ScanEvent.RequestDelete -> askDelete(event.name)
            ScanEvent.ConfirmDelete -> delete()
            ScanEvent.DismissDelete -> askDelete(null)
            is ScanEvent.SetPicking -> pick(if (event.picking) emptyList() else null)
            is ScanEvent.Pick -> pick(picked?.let { if (event.name in it) it - event.name else it + event.name })
            ScanEvent.CloseComparison -> host.updateScan { it.copy(comparison = null) }
            is ScanEvent.SetOptions -> scope.launch { settings.save(event.options) }
        }
    }

    /** Scans a car the app hasn't met yet, if the user left that switched on. */
    fun onConnected(connected: ScanTarget) {
        target = connected
        host.updateScan { it.copy(result = null) }
        if (connected.source == DEMO_SOURCE) return
        scope.launch {
            val isWanted = settings.options.first().auto && !settings.isScanned(connected.fingerprint)
            if (isWanted && target === connected) start()
        }
    }

    /** The link is gone; a running scan ends and keeps what it has. */
    fun onDisconnected() {
        target = null
        job?.cancel()
    }

    private fun start() {
        val car = target ?: return
        if (job?.isActive == true) return
        job =
            scope.launch {
                val options = settings.options.first()
                val scanner =
                    VehicleScanner(car.session, car.link, options.makerData, clock, host::awaitTurn) { progress ->
                        host.updateScan { it.copy(progress = progress) }
                    }
                host.updateScan { it.copy(progress = ScanProgress(ScanStep.ADAPTER, 0, 1), result = null) }
                var complete = false
                try {
                    complete = scanner.run()
                } catch (e: TransportClosedException) {
                    // The connection's owner reports the lost link; here it only means the scan is over.
                } finally {
                    withContext(NonCancellable) { finish(scanner.capture(info(car), complete), car) }
                }
            }
    }

    private suspend fun finish(
        capture: VehicleCapture,
        car: ScanTarget,
    ) {
        val summary = capture.summarize()
        // Stopped before the car said anything: nothing worth a file.
        val isUseful = summary.values.isNotEmpty() || summary.undecoded.isNotEmpty()
        val file = if (isUseful) saveOrNull(capture) else null
        if (capture.complete && file != null && car.source != DEMO_SOURCE) settings.markScanned(car.fingerprint)
        host.updateScan {
            it.copy(
                progress = null,
                result = if (isUseful) capture.toResult(file?.name, summary) else null,
            )
        }
        if (isUseful) host.onScanned(car.historyCar, summary)
        if (isUseful) host.showMessage(if (file == null) UserMessage.SAVE_FAILED else UserMessage.SCAN_SAVED)
        refresh()
    }

    private suspend fun saveOrNull(capture: VehicleCapture): SavedCapture? =
        try {
            store.save(capture, wallClock())
        } catch (e: IOException) {
            null
        }

    private fun open(name: String) {
        scope.launch {
            val capture = store.load(name)
            if (capture == null) {
                host.showMessage(UserMessage.SCAN_UNREADABLE)
            } else {
                host.updateScan { it.copy(result = capture.toResult(name, capture.summarize()), comparison = null) }
            }
        }
    }

    private fun pick(names: List<String>?) {
        val isComplete = names?.size == 2
        picked = names.takeUnless { isComplete }
        host.updateScan { it.copy(picked = picked) }
        if (names == null || !isComplete) return
        scope.launch {
            val captures = names.mapNotNull { store.load(it) }
            if (captures.size == 2) {
                val comparison = ScanComparison.of(captures[0], captures[1])
                host.updateScan { it.copy(comparison = comparison, result = null) }
            } else {
                host.showMessage(UserMessage.SCAN_UNREADABLE)
            }
        }
    }

    private fun askDelete(name: String?) {
        pendingDelete = name
        host.updateScan { it.copy(confirmDelete = name) }
    }

    private fun delete() {
        val name = pendingDelete ?: return
        askDelete(null)
        scope.launch {
            store.delete(name)
            host.updateScan { if (it.result?.fileName == name) it.copy(result = null) else it }
            refresh()
        }
    }

    private suspend fun refresh() {
        val saved = store.list()
        host.updateScan { it.copy(saved = saved) }
    }

    private fun info(car: ScanTarget) =
        CaptureInfo(
            app = dependencies.appVersion,
            createdAt = Instant.ofEpochMilli(wallClock()).toString(),
            source = car.source,
            brand = car.car?.brandId,
            model = car.car?.modelId,
            year = car.car?.year?.name,
            ecuProfile = car.ecuProfileId,
        )

    private fun VehicleCapture.toResult(
        fileName: String?,
        summary: CaptureSummary,
    ) = ScanResult(fileName, complete, ecus.size, summary)
}
