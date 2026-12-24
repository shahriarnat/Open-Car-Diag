package com.opencardiag.core.obd

import com.opencardiag.core.obd.elm.AdapterVoltage
import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.elm.ElmResponse
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcDecoder
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.obd.FreezeFrame
import com.opencardiag.core.obd.obd.MonitorStatus
import com.opencardiag.core.obd.obd.ObdDecoder
import com.opencardiag.core.obd.obd.ObdFrames
import com.opencardiag.core.obd.obd.PidDefinition
import com.opencardiag.core.obd.obd.PidValue
import com.opencardiag.core.obd.obd.Pids
import com.opencardiag.core.obd.obd.SupportBitmap
import com.opencardiag.core.obd.obd.fmt
import com.opencardiag.core.obd.obd.u
import com.opencardiag.core.obd.vehicle.ProtocolAttempt

/** Outcome of an OBD request that may fail in a way the UI should explain. */
sealed interface ObdResult<out T> {
    data class Success<T>(val value: T) : ObdResult<T>

    /** The vehicle answered `NO DATA` or answered without the expected content. */
    data object NotSupported : ObdResult<Nothing>

    data class Failure(val response: ElmResponse) : ObdResult<Nothing>
}

data class EcuLink(val protocol: ElmProtocol, val header: String?, val supportedPids: Set<Int>)

/**
 * Standard OBD-II operations (SAE J1979) on top of an [ElmSession]. Read-only except [clearDtcs].
 */
class ObdClient(private val session: ElmSession) {
    var link: EcuLink? = null
        private set

    private companion object {
        /** "Supported PIDs" requests come every 0x20 PIDs: 0100, 0120, ... up to 01C0. */
        const val SUPPORTED_PIDS_STEP = 0x20
        const val LAST_SUPPORTED_PIDS_BASE = 0xC0
        const val MODE_01_RESPONSE = 0x41
        const val MODE_04_RESPONSE = 0x44
        const val EVAP_SERVICE = 0x08
        const val MODE_08_RESPONSE = 0x48
        const val EVAP_TEST_ID = 0x01

        /** Mode 08 always carries five data bytes; the leak test needs none, so they are zero. */
        const val EVAP_TEST_COMMAND = "08010000000000"
    }

    /**
     * Tries each attempt in order until the vehicle answers `0100`. Returns the first working link, or null.
     */
    suspend fun connect(attempts: List<ProtocolAttempt>): EcuLink? {
        var customHeaderActive = false
        var adapterOk = true
        var found: EcuLink? = null
        val remaining = attempts.iterator()
        while (found == null && adapterOk && remaining.hasNext()) {
            val attempt = remaining.next()
            // ELM327 has no "reset header only" command; a full re-init restores the default functional header.
            if (customHeaderActive && attempt.header == null) {
                adapterOk = session.initialize() != null
                customHeaderActive = false
            }
            if (adapterOk) {
                customHeaderActive = customHeaderActive || attempt.header != null
                found = tryAttempt(attempt)
            }
        }
        link = found
        return found
    }

    /** Selects the protocol (and header) of [attempt] and asks for `0100`. Null when the car does not answer. */
    private suspend fun tryAttempt(attempt: ProtocolAttempt): EcuLink? {
        val headerOk =
            session.send(attempt.protocol.setCommand) is ElmResponse.Ok &&
                (attempt.header == null || session.send("ATSH" + attempt.header.replace(" ", "")) is ElmResponse.Ok)
        val answer = if (headerOk) session.send("0100", timeout = ElmSession.SEARCH_TIMEOUT) else null
        val firstPids =
            (answer as? ElmResponse.Ok)
                ?.let { ObdDecoder.decodeSupportedPids(0x00, ObdFrames.payloads(it.lines)) }
                .orEmpty()
        if (firstPids.isEmpty()) return null

        val protocol =
            if (attempt.protocol == ElmProtocol.AUTO) {
                (session.send("ATDPN") as? ElmResponse.Ok)?.lines?.firstOrNull()?.let(ElmProtocol::fromDpn)
                    ?: ElmProtocol.AUTO
            } else {
                attempt.protocol
            }
        return EcuLink(protocol, attempt.header, firstPids + readMoreSupportedPids(firstPids))
    }

    private suspend fun readMoreSupportedPids(first: Set<Int>): Set<Int> {
        val result = mutableSetOf<Int>()
        var base = SUPPORTED_PIDS_STEP
        var hasNext = SUPPORTED_PIDS_STEP in first
        while (hasNext && base <= LAST_SUPPORTED_PIDS_BASE) {
            val answer = session.send(Pids.supportedPidsCommand(base)) as? ElmResponse.Ok ?: break
            val pids = ObdDecoder.decodeSupportedPids(base, ObdFrames.payloads(answer.lines))
            result += pids
            hasNext = (base + SUPPORTED_PIDS_STEP) in pids
            base += SUPPORTED_PIDS_STEP
        }
        return result
    }

    suspend fun readPid(definition: PidDefinition): ObdResult<PidValue> =
        request(definition.requestCommand) { ObdDecoder.decodePid(definition, it) }

    /** Several values carried by the answer to one PID, e.g. the voltage and the lambda of a wideband sensor. */
    suspend fun readPids(definitions: List<PidDefinition>): ObdResult<List<PidValue>> {
        require(definitions.distinctBy { it.pid }.size == 1) { "one request reads one PID" }
        return request(definitions.first().requestCommand) { payloads ->
            definitions.mapNotNull { ObdDecoder.decodePid(it, payloads) }.ifEmpty { null }
        }
    }

    /** The first data byte of a PID that carries a code, not a quantity: fuel system status (03), fuel type (51). */
    suspend fun readCode(pid: Int): ObdResult<Int> =
        request(fmt("01%02X", pid)) { payloads ->
            payloads.firstOrNull { it.size > 2 && it[0].u() == MODE_01_RESPONSE && it[1].u() == pid }?.get(2)?.u()
        }

    /**
     * Battery voltage measured by the adapter itself on OBD pin 16 (`ATRV`). Works on every car, including ECUs
     * without PID 0x42, but the adapter answers even when the ECU is silent: it says nothing about the link.
     */
    suspend fun readAdapterVoltage(): ObdResult<Double> =
        when (val answer = session.send("ATRV")) {
            is ElmResponse.Ok -> {
                AdapterVoltage.parse(answer.lines)?.let { ObdResult.Success(it) } ?: ObdResult.NotSupported
            }

            ElmResponse.Timeout -> {
                ObdResult.Failure(answer)
            }

            else -> {
                ObdResult.NotSupported
            }
        }

    suspend fun readMonitorStatus(): ObdResult<MonitorStatus> = request("0101") { ObdDecoder.decodeMonitorStatus(it) }

    suspend fun readVin(): ObdResult<String> = request("0902", ElmSession.SEARCH_TIMEOUT) { ObdDecoder.decodeVin(it) }

    /**
     * Mode 02, frame 0: engine values stored when the code in [FreezeFrame.cause] was set.
     *
     * [ObdResult.NotSupported] when no frame is stored (or the ECU doesn't do mode 02). Asks only for PIDs the ECU
     * advertises: on K-Line every unanswered request costs seconds.
     */
    suspend fun readFreezeFrame(): ObdResult<FreezeFrame> {
        val causeAnswer = session.send(Pids.freezeFrameCommand(ObdDecoder.FREEZE_FRAME_DTC_PID))
        if (causeAnswer !is ElmResponse.Ok) {
            return if (causeAnswer == ElmResponse.Timeout) ObdResult.Failure(causeAnswer) else ObdResult.NotSupported
        }
        // `00 00` or an answer without our header: no freeze frame.
        val cause =
            ObdDecoder.decodeFreezeFrameDtc(ObdFrames.payloads(causeAnswer.lines)) ?: return ObdResult.NotSupported

        val supported = readFreezeFrameSupport()
        val values =
            Pids.all.filter { it.pid in supported }.groupBy { it.pid }.flatMap { (pid, definitions) ->
                val answer = session.send(Pids.freezeFrameCommand(pid)) as? ElmResponse.Ok
                val payloads = answer?.let { ObdFrames.payloads(it.lines) }.orEmpty()
                definitions.mapNotNull { ObdDecoder.decodeFreezeFramePid(it, payloads) }
            }
        return ObdResult.Success(FreezeFrame(cause, values))
    }

    /** `020000`, then `022000`… while the previous bitmap advertises the next one. */
    private suspend fun readFreezeFrameSupport(): Set<Int> {
        val result = mutableSetOf<Int>()
        var base = 0
        var hasNext = true
        while (hasNext && base <= LAST_SUPPORTED_PIDS_BASE) {
            val answer = session.send(Pids.freezeFrameCommand(base)) as? ElmResponse.Ok ?: break
            val pids = ObdDecoder.decodeFreezeFrameSupportedPids(base, ObdFrames.payloads(answer.lines))
            result += pids
            hasNext = (base + SUPPORTED_PIDS_STEP) in pids
            base += SUPPORTED_PIDS_STEP
        }
        return result
    }

    suspend fun readDtcs(kind: DtcKind = DtcKind.STORED): ObdResult<List<DtcCode>> {
        val isCan = link?.protocol?.isCan ?: false
        return when (val answer = session.send(kind.requestCommand, ElmSession.SEARCH_TIMEOUT)) {
            // For DTC requests NO DATA means "no codes" on many ECUs.
            ElmResponse.NoData -> {
                ObdResult.Success(emptyList())
            }

            is ElmResponse.Ok -> {
                ObdResult.Success(
                    DtcDecoder.decodeResponse(kind, ObdFrames.payloads(answer.lines), isCan),
                )
            }

            else -> {
                ObdResult.Failure(answer)
            }
        }
    }

    /**
     * Mode 04: clears stored codes, freeze frames and readiness monitors, and turns the MIL off.
     *
     * Destructive. Callers must get explicit user confirmation and should advise doing it with the engine off.
     */
    suspend fun clearDtcs(): ObdResult<Unit> =
        when (val answer = session.send("04", ElmSession.SEARCH_TIMEOUT)) {
            is ElmResponse.Ok -> {
                if (ObdFrames.payloads(answer.lines).any { it.isNotEmpty() && it[0].toInt() == MODE_04_RESPONSE }) {
                    ObdResult.Success(Unit)
                } else {
                    ObdResult.Failure(answer)
                }
            }

            ElmResponse.NoData -> {
                ObdResult.NotSupported
            }

            else -> {
                ObdResult.Failure(answer)
            }
        }

    /**
     * Mode 08 TID 01: asks the ECU to close the fuel-vapour (EVAP) system so it can be checked for leaks. The ECU
     * decides when to open it again, normally at the next engine start.
     *
     * An actuation, not a read. Callers must get explicit user confirmation. Nothing is actuated when the ECU doesn't
     * advertise the test.
     */
    suspend fun startEvapLeakTest(): ObdResult<Unit> {
        val support = session.send("0800")
        if (support == ElmResponse.Timeout) return ObdResult.Failure(support)
        val lines = (support as? ElmResponse.Ok)?.lines.orEmpty()
        val tests = SupportBitmap.decode(EVAP_SERVICE, 0x00, ObdFrames.payloads(lines))
        if (EVAP_TEST_ID !in tests) return ObdResult.NotSupported
        return request(EVAP_TEST_COMMAND) { payloads ->
            Unit.takeIf { payloads.any { it.size >= 2 && it[0].u() == MODE_08_RESPONSE && it[1].u() == EVAP_TEST_ID } }
        }
    }

    private suspend fun <T> request(
        command: String,
        timeout: kotlin.time.Duration = ElmSession.DEFAULT_TIMEOUT,
        decode: (List<ByteArray>) -> T?,
    ): ObdResult<T> =
        when (val answer = session.send(command, timeout)) {
            is ElmResponse.Ok -> {
                decode(ObdFrames.payloads(answer.lines))?.let { ObdResult.Success(it) }
                    ?: ObdResult.NotSupported
            }

            ElmResponse.NoData -> {
                ObdResult.NotSupported
            }

            else -> {
                ObdResult.Failure(answer)
            }
        }
}
