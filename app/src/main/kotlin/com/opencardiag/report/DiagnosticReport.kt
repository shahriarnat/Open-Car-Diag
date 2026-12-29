package com.opencardiag.report

import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.obd.MonitorReadiness
import com.opencardiag.ui.ConnectionUi
import com.opencardiag.ui.FreezeFrameUi
import com.opencardiag.ui.MainUiState
import java.io.IOException

/**
 * Everything a diagnostic report shows, as plain data; [ReportStore] turns it into a document in the app language.
 * The VIN is included in full: the user makes this report on purpose, typically for their mechanic or a buyer.
 */
data class DiagnosticReport(
    val createdAtMillis: Long,
    /** Null for the demo car. */
    val adapterName: String?,
    val protocolName: String?,
    val vin: String?,
    val milOn: Boolean?,
    val stored: List<DtcCode>,
    val pending: List<DtcCode>,
    val permanent: List<DtcCode>,
    val readiness: List<MonitorReadiness>,
    val diesel: Boolean,
    val freezeFrame: FreezeFrameUi?,
    /** Codes that couldn't be read: the report must not pass them off as "none". */
    val unread: Set<DtcKind> = emptySet(),
)

/** Null until the trouble codes have been read: a report without them would mislead. */
fun MainUiState.toReport(nowMillis: Long): DiagnosticReport? {
    if (!dtc.loaded) return null
    val connected = connection as? ConnectionUi.Connected
    return DiagnosticReport(
        createdAtMillis = nowMillis,
        adapterName = connected?.adapterName,
        protocolName = connected?.protocolName,
        vin = dtc.vin,
        milOn = dtc.milOn,
        stored = dtc.stored,
        pending = dtc.pending,
        permanent = dtc.permanent,
        readiness = dtc.readiness,
        diesel = dtc.diesel,
        freezeFrame = dtc.freezeFrame,
        unread = dtc.failed,
    )
}

/** For the share action: asking before the codes were read is reported like any other failed save. */
fun MainUiState.reportOrThrow(nowMillis: Long): DiagnosticReport =
    toReport(nowMillis) ?: throw IOException("Trouble codes have not been read yet")

/** Saves a report where the user can share it. */
interface ReportStore {
    /**
     * Returns a content URI string.
     *
     * @throws IOException when the file can't be written.
     */
    suspend fun save(report: DiagnosticReport): String
}
