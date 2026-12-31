package com.opencardiag.ui

import com.opencardiag.core.obd.capture.VehicleCapture
import com.opencardiag.core.obd.log.TrafficLog
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.transport.ObdTransport
import com.opencardiag.core.obd.transport.ScriptedTransport
import com.opencardiag.data.AdapterAvailability
import com.opencardiag.data.AdapterInfo
import com.opencardiag.data.CaptureStore
import com.opencardiag.data.CarFuelSettings
import com.opencardiag.data.ConnectionSource
import com.opencardiag.data.DashboardLayout
import com.opencardiag.data.DashboardSettings
import com.opencardiag.data.FuelSettings
import com.opencardiag.data.History
import com.opencardiag.data.HistoryStore
import com.opencardiag.data.LogStore
import com.opencardiag.data.RecordingStore
import com.opencardiag.data.SavedCapture
import com.opencardiag.data.SavedRecording
import com.opencardiag.data.ScanOptions
import com.opencardiag.data.ScanSettings
import com.opencardiag.data.TransportFactory
import com.opencardiag.report.DiagnosticReport
import com.opencardiag.report.ReportStore
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException

internal class FakeTransportFactory(
    private val makeTransport: () -> ScriptedTransport = { DemoVehicle().transport() },
) : TransportFactory {
    val opened = mutableListOf<ScriptedTransport>()
    var failOpen = false

    override fun availability(): AdapterAvailability = AdapterAvailability.Ready(listOf(ADAPTER))

    override suspend fun open(source: ConnectionSource): ObdTransport {
        if (failOpen) throw IOException("socket failed")
        return makeTransport().also { opened += it }
    }

    companion object {
        val ADAPTER = AdapterInfo("00:1D:A5:68:98:8B", "OBDII")
    }
}

internal class FakeDashboardSettings(
    initial: DashboardLayout = DashboardLayout(),
) : DashboardSettings {
    override val layout = MutableStateFlow(initial)

    override suspend fun save(layout: DashboardLayout) {
        this.layout.value = layout
    }
}

internal class FakeLogStore : LogStore {
    var saved: String? = null
    var failSave = false

    override suspend fun save(
        log: TrafficLog,
        source: String,
    ): String {
        if (failSave) throw IOException("disk full")
        saved = log.render(listOf("source $source"))
        return "content://test/adapter-log.txt"
    }
}

internal class FakeReportStore : ReportStore {
    val saved = mutableListOf<DiagnosticReport>()

    override suspend fun save(report: DiagnosticReport): String {
        saved += report
        return "content://test/diagnostic-report.pdf"
    }
}

internal class FakeCaptureStore : CaptureStore {
    val files = linkedMapOf<String, VehicleCapture>()
    var failSave = false

    override suspend fun list(): List<SavedCapture> = files.keys.reversed().map { SavedCapture(it, 0, 1_000) }

    override suspend fun save(
        capture: VehicleCapture,
        atMillis: Long,
    ): SavedCapture {
        if (failSave) throw IOException("disk full")
        val name = "scan-${files.size + 1}.json"
        files[name] = capture
        return SavedCapture(name, atMillis, 1_000)
    }

    override suspend fun load(name: String): VehicleCapture? = files[name]

    override suspend fun delete(name: String) {
        files -= name
    }

    override suspend fun uri(name: String): String = "content://test/$name"
}

internal class FakeScanSettings(
    initial: ScanOptions = ScanOptions(),
) : ScanSettings {
    override val options = MutableStateFlow(initial)
    val scanned = mutableSetOf<String>()

    override suspend fun save(options: ScanOptions) {
        this.options.value = options
    }

    override suspend fun isScanned(car: String): Boolean = car in scanned

    override suspend fun markScanned(car: String) {
        scanned += car
    }
}

internal class FakeFuelSettings : FuelSettings {
    val saved = mutableMapOf<String, CarFuelSettings>()

    override suspend fun load(car: String): CarFuelSettings = saved[car] ?: CarFuelSettings()

    override suspend fun save(
        car: String,
        settings: CarFuelSettings,
    ) {
        saved[car] = settings
    }
}

internal class FakeHistoryStore : HistoryStore {
    override val history = MutableStateFlow(History())

    override suspend fun load() = Unit

    override suspend fun update(change: (History) -> History) {
        history.value = change(history.value)
    }
}

internal class FakeRecordingStore : RecordingStore {
    val files = linkedMapOf<String, String>()
    var failAppend = false

    override suspend fun list(): List<SavedRecording> =
        files.map { (name, text) -> SavedRecording(name, 0, text.length.toLong()) }

    override suspend fun create(
        atMillis: Long,
        text: String,
    ): String = "recording-${files.size + 1}.csv".also { files[it] = text }

    override suspend fun append(
        name: String,
        text: String,
    ) {
        if (failAppend) throw IOException("disk full")
        files[name] = files.getValue(name) + text
    }

    override suspend fun delete(name: String) {
        files -= name
    }

    override suspend fun uri(name: String): String = "content://test/$name"
}
