package com.opencardiag.core.obd.capture

import com.opencardiag.core.obd.EcuLink
import com.opencardiag.core.obd.elm.ElmCommands
import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.elm.ElmResponse
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.obd.ObdDecoder
import com.opencardiag.core.obd.obd.ObdFrames
import com.opencardiag.core.obd.obd.Pids
import com.opencardiag.core.obd.obd.SupportBitmap
import com.opencardiag.core.obd.obd.VehicleInfoDecoder
import com.opencardiag.core.obd.obd.fmt
import com.opencardiag.core.obd.obd.u
import com.opencardiag.core.obd.transport.TransportClosedException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.time.Duration

/** The parts of a full scan, in the order they run. */
enum class ScanStep { ADAPTER, ECUS, LIVE, INFO, CODES, FREEZE_FRAME, MONITORS, MAKER_ID, MAKER_DATA, SAMPLES }

/** Requests [done] of [total] within [step]. */
data class ScanProgress(val step: ScanStep, val done: Int, val total: Int)

/**
 * Reads everything the car is willing to tell, and keeps the raw answers. Sends only [ReadOnlyCommands].
 *
 * Every request goes through [session], so live data may keep polling meanwhile; requests that need another header or
 * headers in the answer run in short exclusive batches and always restore the link's own settings.
 *
 * @param makerData also ask each ECU for its manufacturer data blocks (KWP2000 / UDS read services).
 * @param awaitTurn suspends while the user is waiting for something else from the car; the scan then pauses.
 */
class VehicleScanner(
    private val session: ElmSession,
    private val link: EcuLink,
    private val makerData: Boolean = true,
    clock: () -> Long = { 0L },
    awaitTurn: suspend () -> Unit = {},
    private val onProgress: (ScanProgress) -> Unit = {},
) {
    private val recorder = ExchangeRecorder(clock, awaitTurn)
    private var ecus: List<EcuAddress> = emptyList()
    private var vin: String? = null

    /**
     * Returns false when the car stopped answering before the end. What was read is in [capture] in every case, also
     * after a cancellation or a [TransportClosedException].
     */
    suspend fun run(): Boolean =
        try {
            readAll()
            true
        } catch (ignored: CarSilentException) {
            false
        }

    private suspend fun readAll() {
        askAll(ScanStep.ADAPTER, ADAPTER_COMMANDS)
        ecus = findEcus()
        val livePids = readLive()
        readInfo()
        askAll(ScanStep.CODES, CODE_COMMANDS, ElmSession.SEARCH_TIMEOUT)
        readFreezeFrame()
        if (link.protocol.isCan) readCanMonitors() else readOlderMonitors()
        val makerBlocks =
            if (makerData) MakerScan(session, link, recorder, onProgress).run(ecus) else emptyList()
        readSamples(livePids, makerBlocks)
        // With the ignition off, some cars leave the adapter saying `NO DATA`: that alone looks like "not supported".
        recorder.requireCar(session, ScanStep.SAMPLES)
    }

    /** What has been read so far, with the car's serial number hidden. */
    fun capture(
        info: CaptureInfo,
        complete: Boolean,
    ): VehicleCapture {
        val exchanges = recorder.exchanges
        val vin =
            vin ?: exchanges.filter { it.command in VinMask.COMMANDS }.firstNotNullOfOrNull { VinMask.find(it.lines) }
        return VehicleCapture(
            info = info,
            protocol = link.protocol,
            header = link.header,
            ecus = ecus,
            vin = vin?.let(VinMask::mask),
            complete = complete,
            exchanges =
                exchanges.map { exchange ->
                    val isVinAnswer = exchange.command in VinMask.COMMANDS
                    val masked =
                        if (isVinAnswer || exchange.step in MAKER_STEPS) {
                            VinMask.mask(exchange.lines, vin, isVinAnswer)
                        } else {
                            // A long text here is a calibration id: hidden only if it holds this car's serial number.
                            VinMask.maskSerial(exchange.lines, vin)
                        }
                    exchange.copy(lines = masked)
                },
        )
    }

    private suspend fun askAll(
        step: ScanStep,
        commands: List<String>,
        timeout: Duration? = null,
    ) {
        commands.forEachIndexed { i, command ->
            onProgress(ScanProgress(step, i, commands.size))
            recorder.ask(session, step, command, timeout)
        }
    }

    /** Repeats `0100` with headers on: the answers then name the ECUs that sent them. */
    private suspend fun findEcus(): List<EcuAddress> {
        onProgress(ScanProgress(ScanStep.ECUS, 0, 1))
        val lines =
            session.exclusive { adapter ->
                if (adapter.send("ATH1") !is ElmResponse.Ok) return@exclusive emptyList()
                try {
                    val answer = recorder.ask(adapter, ScanStep.ECUS, "0100", ElmSession.SEARCH_TIMEOUT)
                    (answer as? ElmResponse.Ok)?.lines.orEmpty()
                } finally {
                    // Without this every later answer would be misread.
                    adapter.restore("ATH0")
                }
            }
        val found = lines.mapNotNull { EcuAddresses.parse(it, link.protocol) }.distinct()
        return found.ifEmpty { listOfNotNull(link.header?.let { EcuAddress(it, it) }) }
    }

    /** Every advertised PID, known to the app or not. Returns the advertised ones. */
    private suspend fun readLive(): Set<Int> {
        val pids = advertised(ScanStep.LIVE, 0x01) { Pids.supportedPidsCommand(it) }
        askAll(ScanStep.LIVE, pids.map { fmt("01%02X", it) })
        return pids
    }

    private suspend fun readInfo() {
        val advertised = advertised(ScanStep.INFO, 0x09) { fmt("09%02X", it) }
        val wanted = advertised.filter { it in INFO_TYPES }.ifEmpty { INFO_TYPES_WHEN_UNKNOWN }
        askAll(ScanStep.INFO, wanted.map { fmt("09%02X", it) }, ElmSession.SEARCH_TIMEOUT)
        vin = payloadsOf("0902").let(ObdDecoder::decodeVin)
    }

    private suspend fun readFreezeFrame() {
        val cause = Pids.freezeFrameCommand(ObdDecoder.FREEZE_FRAME_DTC_PID)
        askAll(ScanStep.FREEZE_FRAME, listOf(cause))
        if (ObdDecoder.decodeFreezeFrameDtc(payloadsOf(cause)) == null) return
        val stored = advertised(ScanStep.FREEZE_FRAME, 0x02) { Pids.freezeFrameCommand(it) }
        askAll(
            ScanStep.FREEZE_FRAME,
            stored.filter { it != ObdDecoder.FREEZE_FRAME_DTC_PID }.map { Pids.freezeFrameCommand(it) },
        )
    }

    private suspend fun readCanMonitors() {
        val monitors = advertised(ScanStep.MONITORS, 0x06) { fmt("06%02X", it) }
        askAll(ScanStep.MONITORS, monitors.map { fmt("06%02X", it) })
    }

    /** Before CAN, oxygen sensors have their own service (05), asked per sensor. */
    private suspend fun readOlderMonitors() {
        val sensors = payloadsOf("0113").firstOrNull { it.size > 2 }?.get(2)?.u() ?: FIRST_SENSOR
        for (bit in 0 until Byte.SIZE_BITS) {
            val sensor = 1 shl bit
            if (sensors and sensor == 0) continue
            val tests = advertised(ScanStep.MONITORS, 0x05, maxBase = 0) { fmt("05%02X%02X", it, sensor) }
            askAll(ScanStep.MONITORS, tests.map { fmt("05%02X%02X", it, sensor) })
        }
        readCanMonitors()
    }

    /**
     * The same values several times over. Manufacturer blocks repeated next to known sensor values are what makes it
     * possible to work out which byte of a block is which sensor.
     */
    private suspend fun readSamples(
        livePids: Set<Int>,
        makerBlocks: List<MakerBlock>,
    ) {
        val known = SAMPLE_PIDS.filter { it in livePids }.map { fmt("01%02X", it) }
        repeat(SAMPLE_ROUNDS) { round ->
            onProgress(ScanProgress(ScanStep.SAMPLES, round, SAMPLE_ROUNDS))
            known.forEach { recorder.ask(session, ScanStep.SAMPLES, it) }
            makerBlocks.take(MAX_SAMPLED_BLOCKS).groupBy { it.header }.forEach { (header, blocks) ->
                recorder.giveWay()
                session.withHeader(link, header) { adapter ->
                    blocks.forEach { recorder.ask(adapter, ScanStep.SAMPLES, it.command, header = header) }
                }
            }
        }
    }

    /** Walks the "supported" bitmaps of [service] while each one advertises the next. Bitmap numbers are left out. */
    private suspend fun advertised(
        step: ScanStep,
        service: Int,
        maxBase: Int = LAST_BASE,
        command: (Int) -> String,
    ): Set<Int> {
        val result = sortedSetOf<Int>()
        var base = 0
        var hasNext = true
        while (hasNext && base <= maxBase) {
            val answer = recorder.ask(session, step, command(base), ElmSession.SEARCH_TIMEOUT)
            val lines = (answer as? ElmResponse.Ok)?.lines.orEmpty()
            val found = SupportBitmap.decode(service, base, ObdFrames.payloads(lines))
            result += found
            base += BASE_STEP
            hasNext = base in found
        }
        return result.filterTo(sortedSetOf()) { it % BASE_STEP != 0 }
    }

    private fun payloadsOf(command: String): List<ByteArray> =
        ObdFrames.payloads(
            recorder.exchanges
                .lastOrNull { it.command == command }
                ?.lines
                .orEmpty(),
        )

    private companion object {
        val ADAPTER_COMMANDS = listOf("ATI", "AT@1", "STI", "ATDP", "ATDPN", "ATRV")
        val CODE_COMMANDS = listOf("03", "07", "0A")
        const val BASE_STEP = 0x20
        const val LAST_BASE = 0xE0
        const val FIRST_SENSOR = 0x01
        const val SAMPLE_ROUNDS = 5
        const val MAX_SAMPLED_BLOCKS = 12

        /** Odd types are message counts on older cars. The ECU's serial number (0D) is left out: it is personal. */
        val INFO_TYPES =
            setOf(
                VehicleInfoDecoder.VIN,
                VehicleInfoDecoder.CALIBRATION_ID,
                VehicleInfoDecoder.CALIBRATION_NUMBER,
                VehicleInfoDecoder.PERFORMANCE_SPARK,
                VehicleInfoDecoder.ECU_NAME,
                VehicleInfoDecoder.PERFORMANCE_DIESEL,
            )
        val INFO_TYPES_WHEN_UNKNOWN = listOf(VehicleInfoDecoder.VIN, VehicleInfoDecoder.CALIBRATION_ID)

        /** Values that move while the engine runs: load, coolant, manifold pressure, speed, air, throttle, voltage. */
        val SAMPLE_PIDS = listOf(0x04, 0x05, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x14, 0x42)
        val MAKER_STEPS = setOf(ScanStep.MAKER_ID, ScanStep.MAKER_DATA, ScanStep.SAMPLES)
    }
}

/** Reads the sender out of an answer line with headers on. */
internal object EcuAddresses {
    private const val CAN_RESPONSE_OFFSET = 8
    private val canEngineResponses = 0x7E8..0x7EF
    private const val HEX = 16

    fun parse(
        line: String,
        protocol: ElmProtocol,
    ): EcuAddress? {
        val text = line.filterNot { it.isWhitespace() }
        if (text.length < MIN_LENGTH || text.any { it.digitToIntOrNull(HEX) == null }) return null
        return when (AddressForm.of(protocol)) {
            AddressForm.CAN_11 -> {
                val id = text.take(3)
                val number = id.toInt(HEX)
                EcuAddress(id, if (number in canEngineResponses) fmt("%03X", number - CAN_RESPONSE_OFFSET) else null)
            }

            // 18 DA F1 <source> …
            AddressForm.CAN_29 -> {
                text.substring(6, 8).let { EcuAddress(it, "DA${it}F1") }
            }

            // <format> F1 <source> …
            AddressForm.KWP -> {
                text.substring(4, 6).let { EcuAddress(it, "81${it}F1") }
            }

            AddressForm.OTHER -> {
                EcuAddress(text.substring(4, 6))
            }
        }
    }

    private const val MIN_LENGTH = 8
}

/** How a protocol addresses ECUs. [broadcast] is the adapter's default `ATSH` value for it. */
internal enum class AddressForm(val broadcast: String?) {
    CAN_11("7DF"),
    CAN_29("DB33F1"),
    KWP("C233F1"),

    /** J1850 and ISO 9141: no per-ECU requests. */
    OTHER(null),
    ;

    companion object {
        fun of(protocol: ElmProtocol): AddressForm =
            when (protocol.code) {
                '6', '8' -> CAN_11
                '7', '9' -> CAN_29
                '4', '5' -> KWP
                else -> OTHER
            }
    }
}

/**
 * Runs [block] while requests are addressed with [header], then restores the link's own header even when cancelled.
 * Returns false, without running it, when the adapter refuses the header.
 */
internal suspend fun ElmSession.withHeader(
    link: EcuLink,
    header: String,
    block: suspend (ElmCommands) -> Unit,
): Boolean {
    val own = link.header?.replace(" ", "")
    val normal = own ?: AddressForm.of(link.protocol).broadcast ?: return false
    return exclusive { adapter ->
        try {
            val isAccepted = header == own || adapter.send("ATSH$header") is ElmResponse.Ok
            if (isAccepted) block(adapter)
            isAccepted
        } finally {
            if (header != own) adapter.restore("ATSH$normal")
        }
    }
}

/** Puts an adapter setting back, also while being cancelled. A closed link has no settings left to restore. */
internal suspend fun ElmCommands.restore(command: String) {
    withContext(NonCancellable) {
        try {
            send(command)
        } catch (ignored: TransportClosedException) {
            // Nothing to restore.
        }
    }
}
