package com.opencardiag.core.obd.capture

import com.opencardiag.core.obd.EcuLink
import com.opencardiag.core.obd.elm.ElmCommands
import com.opencardiag.core.obd.elm.ElmResponse
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.obd.ObdFrames
import com.opencardiag.core.obd.obd.fmt
import com.opencardiag.core.obd.obd.u

/** A manufacturer data block that the ECU behind [header] answered. */
internal data class MakerBlock(val header: String, val command: String)

/**
 * Asks each ECU, by its own address, for its identification, manufacturer trouble codes and numbered data blocks.
 * There is no public list of what the blocks mean; the capture is how that list gets written.
 *
 * Uses read services in the ECU's default session only: no session change, no security access.
 */
internal class MakerScan(
    private val session: ElmSession,
    private val link: EcuLink,
    private val recorder: ExchangeRecorder,
    private val onProgress: (ScanProgress) -> Unit,
) {
    private class Service(val step: ScanStep, val commands: List<String>)

    /** ECUs that let every direct request fail; the car itself still answers. */
    private val silentHeaders = mutableSetOf<String>()

    /** Returns the data blocks worth sampling again. */
    suspend fun run(ecus: List<EcuAddress>): List<MakerBlock> {
        val services = if (link.protocol.isCan) CAN_SERVICES else K_LINE_SERVICES
        val headers = ecus.mapNotNull { it.requestHeader }
        val blocks = mutableListOf<MakerBlock>()
        for (step in listOf(ScanStep.MAKER_ID, ScanStep.MAKER_DATA)) {
            val work = headers.flatMap { header -> services.filter { it.step == step }.map { header to it } }
            val total = work.sumOf { (_, service) -> service.commands.size }
            var done = 0
            for ((header, service) in work) {
                if (header !in silentHeaders) {
                    val answered = ask(header, service) { onProgress(ScanProgress(step, done + it, total)) }
                    if (step == ScanStep.MAKER_DATA) blocks += answered
                }
                done += service.commands.size
            }
        }
        return blocks
    }

    /** One service on one ECU; gives up early when the ECU doesn't have the service. */
    private suspend fun ask(
        header: String,
        service: Service,
        onAsked: (Int) -> Unit,
    ): List<MakerBlock> {
        val answered = mutableListOf<MakerBlock>()
        var asked = 0
        var refusals = 0
        var hasService = true

        suspend fun askOne(
            adapter: ElmCommands,
            command: String,
        ) {
            onAsked(asked++)
            // One refusal shows how the ECU says no; hundreds more would only bloat the file.
            val answer =
                recorder.ask(adapter, service.step, command, header = header) {
                    it.isPositive(command) || refusals == 0
                }
            if (answer.isPositive(command)) answered += MakerBlock(header, command) else refusals++
            val isSilent = answered.isEmpty() && refusals >= MAX_SILENT && answer !is ElmResponse.Ok
            hasService = !isSilent && !answer.saysNoSuchService()
        }

        // Short batches: live data and the other screens get their turn in between.
        val batches = service.commands.chunked(BATCH).iterator()
        while (hasService && batches.hasNext()) {
            val batch = batches.next()
            recorder.giveWay()
            val isReachable =
                try {
                    session.withHeader(link, header) { adapter ->
                        batch.forEach { if (hasService) askOne(adapter, it) }
                    }
                } catch (ignored: CarSilentException) {
                    // Many units can't be asked directly. That only ends the scan if the car itself is gone too.
                    recorder.requireCar(session, service.step)
                    silentHeaders += header
                    false
                }
            hasService = hasService && isReachable
        }
        return answered
    }

    private fun ElmResponse.isPositive(command: String): Boolean {
        val expected = command.take(2).toInt(HEX) + POSITIVE_OFFSET
        return this is ElmResponse.Ok && ObdFrames.payloads(lines).any { it.isNotEmpty() && it[0].u() == expected }
    }

    /** `7F <service> 11` (not supported) or `7F` (not in this session). */
    private fun ElmResponse.saysNoSuchService(): Boolean =
        this is ElmResponse.Ok &&
            ObdFrames.payloads(lines).any { it.size >= 3 && it[0].u() == NEGATIVE && it[2].u() in NO_SUCH_SERVICE }

    private companion object {
        const val HEX = 16
        const val BATCH = 8
        const val MAX_SILENT = 3
        const val POSITIVE_OFFSET = 0x40
        const val NEGATIVE = 0x7F
        val NO_SUCH_SERVICE = setOf(0x11, 0x7F)

        /** Not asked for: the ECU's serial number (8C) and the last workshop's code (98) identify one car or owner. */
        val PERSONAL_IDS = setOf(0x8C, 0x98)
        val IDENTIFICATION_IDS = (0x80..0x9F) - PERSONAL_IDS

        /** UDS keeps the same meanings at F180–F19F; F1A0–F1FF is free for manufacturers. */
        val UDS_IDS = IDENTIFICATION_IDS + (0xA0..0xFF)

        val kwpIdentification = Service(ScanStep.MAKER_ID, IDENTIFICATION_IDS.map { fmt("1A%02X", it) })
        val kwpCodes = Service(ScanStep.MAKER_ID, listOf("1800FF00"))
        val localData = Service(ScanStep.MAKER_DATA, (0x00..0xFF).map { fmt("21%02X", it) })

        val K_LINE_SERVICES = listOf(kwpIdentification, kwpCodes, localData)
        val CAN_SERVICES =
            listOf(
                Service(ScanStep.MAKER_ID, UDS_IDS.map { fmt("22F1%02X", it) }),
                Service(ScanStep.MAKER_ID, listOf("1902FF")),
                kwpIdentification,
                kwpCodes,
                localData,
            )
    }
}
