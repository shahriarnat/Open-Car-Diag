package com.opencardiag.core.obd.capture

import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcDecoder
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.obd.FuelControl
import com.opencardiag.core.obd.obd.FuelType
import com.opencardiag.core.obd.obd.MonitorTest
import com.opencardiag.core.obd.obd.MonitorTestDecoder
import com.opencardiag.core.obd.obd.ObdDecoder
import com.opencardiag.core.obd.obd.ObdFrames
import com.opencardiag.core.obd.obd.PerformanceTracking
import com.opencardiag.core.obd.obd.PidValue
import com.opencardiag.core.obd.obd.Pids
import com.opencardiag.core.obd.obd.VehicleInfoDecoder
import com.opencardiag.core.obd.obd.fmt
import com.opencardiag.core.obd.obd.obdStandardName
import com.opencardiag.core.obd.obd.u
import com.opencardiag.core.obd.vehicle.KnownEcu

/** What the app understands of a [VehicleCapture], and how much it doesn't. */
data class CaptureSummary(
    val vin: String?,
    /** Null when the app doesn't know the calibration ID. */
    val ecu: KnownEcu?,
    val calibrationIds: List<String>,
    val calibrationNumbers: List<String>,
    val ecuNames: List<String>,
    val obdStandard: String?,
    val fuelType: FuelType?,
    val fuelControl: FuelControl?,
    val values: List<PidValue>,
    val stored: List<DtcCode>,
    val pending: List<DtcCode>,
    val permanent: List<DtcCode>,
    /** Kinds of codes the car was not asked for or didn't answer: their empty list does not mean "no codes". */
    val unread: Set<DtcKind>,
    /** The part of [unread] worth telling: only CAN cars have permanent codes. */
    val failed: Set<DtcKind>,
    val tests: List<MonitorTest>,
    val performance: PerformanceTracking?,
    /** Requests the car answered but the app can't decode yet: the to-do list for the next version. */
    val undecoded: List<CapturedExchange>,
)

/** PIDs used without a [Pids] entry: monitors, freeze-frame code, fuel control, sensor layout, standard, fuel. */
private val DECODED_ELSEWHERE = setOf(0x01, 0x02, 0x03, 0x13, 0x1C, 0x1D, 0x51)
private const val SUPPORT_STEP = 0x20
private const val HEX = 16
private const val PID_FUEL_CONTROL = "0103"
private const val PID_OBD_STANDARD = "011C"
private const val PID_FUEL_TYPE = "0151"

fun VehicleCapture.summarize(): CaptureSummary {
    // Leaves out the pass with headers on and the repeated samples; the first answer of the scan itself counts.
    val answers =
        exchanges.filter {
            it.status == ExchangeStatus.OK && it.step != ScanStep.ECUS && it.step != ScanStep.SAMPLES
        }
    val byCommand = answers.groupBy({ it.command }, { ObdFrames.payloads(it.lines) }).mapValues { it.value.first() }

    fun payloads(command: String) = byCommand[command].orEmpty()

    fun firstByte(command: String) = payloads(command).firstOrNull { it.size > 2 }?.get(2)?.u()

    fun codes(kind: DtcKind) = DtcDecoder.decodeResponse(kind, payloads(kind.requestCommand), protocol.isCan)

    val monitorAnswers =
        answers
            .filter { it.step == ScanStep.MONITORS && it.number % SUPPORT_STEP != 0 }
            .map { ObdFrames.payloads(it.lines) }
    val calibrationIds = VehicleInfoDecoder.calibrationIds(payloads("0904"), protocol.isCan)
    val ecu = KnownEcu.of(calibrationIds)
    return CaptureSummary(
        vin = vin,
        ecu = ecu,
        calibrationIds = calibrationIds,
        calibrationNumbers = VehicleInfoDecoder.calibrationNumbers(payloads("0906"), protocol.isCan),
        ecuNames = VehicleInfoDecoder.ecuNames(payloads("090A"), protocol.isCan),
        obdStandard = firstByte(PID_OBD_STANDARD)?.let(::obdStandardName),
        fuelType = firstByte(PID_FUEL_TYPE)?.let(FuelType::of),
        fuelControl = firstByte(PID_FUEL_CONTROL)?.let(FuelControl::of),
        values = Pids.all.mapNotNull { ObdDecoder.decodePid(it, payloads(it.requestCommand)) },
        stored = codes(DtcKind.STORED),
        pending = codes(DtcKind.PENDING),
        permanent = codes(DtcKind.PERMANENT),
        unread = DtcKind.entries.filterNot(::wasRead).toSet(),
        failed =
            DtcKind.entries
                .filterNot { wasRead(it) || (it == DtcKind.PERMANENT && !protocol.isCan) }
                .toSet(),
        tests =
            monitorAnswers.flatMap {
                val monitorTests =
                    if (protocol.isCan) {
                        MonitorTestDecoder.decodeCan(it)
                    } else {
                        MonitorTestDecoder.decodeKLine(it, hasStandardIds = ecu?.usesStandardTestIds == true)
                    }
                MonitorTestDecoder.decodeOxygenSensor(it) + monitorTests
            },
        performance =
            VehicleInfoDecoder.performance(VehicleInfoDecoder.PERFORMANCE_SPARK, payloads("0908"), protocol.isCan)
                ?: VehicleInfoDecoder.performance(
                    VehicleInfoDecoder.PERFORMANCE_DIESEL,
                    payloads("090B"),
                    protocol.isCan,
                ),
        undecoded = answers.filter { it.isUndecoded() },
    )
}

/** NO DATA counts: it is how many ECUs say that there are no codes (see `ObdClient.readDtcs`). */
private fun VehicleCapture.wasRead(kind: DtcKind): Boolean =
    exchanges.any {
        it.step == ScanStep.CODES &&
            it.command == kind.requestCommand &&
            (it.status == ExchangeStatus.OK || it.status == ExchangeStatus.NO_DATA)
    }

/** The PID, monitor or test asked for: the byte after the service. */
private val CapturedExchange.number: Int get() = command.substring(2, 4).toInt(HEX)

private fun CapturedExchange.isUndecoded(): Boolean =
    when (step) {
        ScanStep.LIVE -> {
            number % SUPPORT_STEP != 0 && number !in DECODED_ELSEWHERE && Pids.byPid(number).isEmpty()
        }

        ScanStep.MAKER_ID, ScanStep.MAKER_DATA -> {
            // `7F …` is a refusal, not data.
            val expected = fmt("%02X", command.take(2).toInt(HEX) + 0x40)
            ObdFrames.payloads(lines).any { it.isNotEmpty() && fmt("%02X", it[0].u()) == expected }
        }

        else -> {
            false
        }
    }
