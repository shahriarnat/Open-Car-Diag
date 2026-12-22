package com.opencardiag.core.obd.capture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.opencardiag.core.obd.EcuLink
import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.obd.FuelType
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.transport.ObdTransport
import com.opencardiag.core.obd.transport.ScriptedTransport
import com.opencardiag.core.obd.vehicle.ProtocolAttempt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test

private val INFO = CaptureInfo(app = "test", createdAt = "2026-01-01T00:00:00Z", source = "demo")

/** Services that change something in the car. A scan must never send them. */
private val FORBIDDEN =
    listOf("04", "08", "10", "11", "14", "27", "28", "2C", "2E", "2F", "30", "31", "32", "33", "34", "3B", "3D", "85")

class VehicleScannerTest {
    private suspend fun connect(transport: ScriptedTransport): Pair<ElmSession, EcuLink> {
        val session = ElmSession(transport)
        session.initialize()
        val link = ObdClient(session).connect(listOf(ProtocolAttempt(ElmProtocol.AUTO, header = null)))
        return session to checkNotNull(link)
    }

    private suspend fun scan(
        transport: ScriptedTransport,
        onProgress: (ScanProgress) -> Unit = {},
    ): VehicleCapture {
        val (session, link) = connect(transport)
        val scanner = VehicleScanner(session, link, onProgress = onProgress)
        scanner.run()
        return scanner.capture(INFO, complete = true)
    }

    @Test
    fun `reads everything the demo car offers`() =
        runTest {
            val capture = scan(DemoVehicle().transport())
            val summary = capture.summarize()

            assertThat(capture.ecus).containsExactly(EcuAddress("11", "8111F1"))
            assertThat(summary.vin).isEqualTo("NAA99999999******")
            assertThat(summary.calibrationIds).containsExactly("DEMO-CAL-100")
            assertThat(summary.calibrationNumbers).containsExactly("1A2B3C4D")
            assertThat(summary.ecuNames).containsExactly("ECM -EngineControl")
            assertThat(summary.obdStandard).isEqualTo("EOBD")
            assertThat(summary.fuelType).isEqualTo(FuelType.PETROL)
            assertThat(summary.stored.map { it.value }).containsExactly("P0133", "P0301")
            assertThat(summary.values.map { it.definition.key })
                .containsAtLeast("engine_rpm", "o2_b1s2", "mil_distance")
            assertThat(summary.tests).hasSize(8)
            assertThat(summary.tests.count { !it.passed }).isEqualTo(1)
            assertThat(summary.performance?.ignitionCycles).isEqualTo(350)
            // What the next version could learn from this car.
            assertThat(summary.undecoded.map { it.command })
                .containsExactly("0103", "0141", "1A80", "1A90", "1800FF00", "2101")
        }

    @Test
    fun `never sends anything that could change the car`() =
        runTest {
            val transport = DemoVehicle().transport()
            scan(transport)

            val sent = transport.sentCommands.filterNot { it.startsWith("AT") || it.startsWith("ST") }
            assertThat(sent.size).isAtLeast(300)
            assertThat(sent.filter { it.take(2) in FORBIDDEN }).isEmpty()
        }

    @Test
    fun `the read-only list refuses every service that changes something`() {
        for (service in FORBIDDEN) {
            assertWithMessage(service).that(ReadOnlyCommands.isAllowed(service + "01")).isFalse()
        }
        for (command in listOf("ATZ", "ATSP0", "ATPP0CSV23", "ATMA", "STP33", "")) {
            assertWithMessage(command).that(ReadOnlyCommands.isAllowed(command)).isFalse()
        }
        for (command in listOf("010C", "0902", "22F190", "ATRV", "ATSH7E0")) {
            assertWithMessage(command).that(ReadOnlyCommands.isAllowed(command)).isTrue()
        }
    }

    @Test
    fun `the serial number of the car is nowhere in the file`() =
        runTest {
            val json = scan(DemoVehicle().transport()).toJson()

            assertThat(json).doesNotContain("NAA999999999")
            // Six 9s in a row, as raw answer bytes.
            assertThat(json).doesNotContain("39 39 39 39 39 39 39 39 39")
            assertThat(json).contains("2A 2A 2A 2A 2A 2A")
        }

    @Test
    fun `leaves the adapter as it found it`() =
        runTest {
            val transport = DemoVehicle().transport()
            scan(transport)

            assertThat(transport.sentCommands.last { it.startsWith("ATH") }).isEqualTo("ATH0")
            assertThat(transport.sentCommands.last { it.startsWith("ATSH") }).isEqualTo("ATSHC233F1")
        }

    @Test
    fun `can skip the manufacturer data`() =
        runTest {
            val transport = DemoVehicle().transport()
            val (session, link) = connect(transport)
            VehicleScanner(session, link, makerData = false).run()

            assertThat(transport.sentCommands.filter { it.startsWith("ATSH") || it.startsWith("21") }).isEmpty()
        }

    @Test
    fun `asks each CAN control unit by its own address`() =
        runTest {
            val transport = canCar()
            val capture = scan(transport)

            assertThat(capture.ecus)
                .containsExactly(EcuAddress("7E8", "7E0"), EcuAddress("7E9", "7E1"))
                .inOrder()
            assertThat(capture.exchanges.filter { it.command == "22F187" }.map { it.header })
                .containsExactly("7E0", "7E1")
            // The engine unit has no service 21; one refusal is enough to know.
            assertThat(capture.exchanges.filter { it.command.startsWith("21") && it.header == "7E0" }).hasSize(1)
            assertThat(transport.sentCommands.last { it.startsWith("ATSH") }).isEqualTo("ATSH7DF")
        }

    @Test
    fun `progress runs through the steps in order and never past the total`() =
        runTest {
            val progress = mutableListOf<ScanProgress>()
            scan(DemoVehicle().transport(), progress::add)

            assertThat(progress.map { it.step }.distinct()).containsExactlyElementsIn(ScanStep.entries).inOrder()
            assertThat(progress.filter { it.done >= it.total }).isEmpty()
        }

    @Test
    fun `gives up when the car stops answering, and keeps what it has`() =
        runTest {
            val car = DemoVehicle()
            var isGone = false
            val transport = ScriptedTransport { if (isGone) null else car.respond(it) }
            val (session, link) = connect(transport)
            val scanner = VehicleScanner(session, link) { if (it.step == ScanStep.CODES) isGone = true }

            assertThat(scanner.run()).isFalse()

            val capture = scanner.capture(INFO, complete = false)
            assertThat(capture.complete).isFalse()
            assertThat(capture.summarize().values).isNotEmpty()
        }

    /** With the ignition off an adapter may keep saying `NO DATA`, the same as for an unsupported request. */
    @Test
    fun `a car that only answers NO DATA at the end was not scanned completely`() =
        runTest {
            val car = DemoVehicle()
            var isGone = false
            val transport =
                ScriptedTransport { if (isGone && !it.startsWith("AT")) "NO DATA" else car.respond(it) }
            val (session, link) = connect(transport)
            val scanner = VehicleScanner(session, link) { if (it.step == ScanStep.MONITORS) isGone = true }

            assertThat(scanner.run()).isFalse()
        }

    /** Regression: five failed manufacturer requests in a row were taken for a car that is gone. */
    @Test
    fun `a control unit that can't be asked directly only costs its manufacturer data`() =
        runTest {
            val car = DemoVehicle()
            var isDirect = false
            val transport =
                ScriptedTransport { command ->
                    if (command.startsWith("ATSH")) isDirect = command == "ATSH8111F1"
                    if (isDirect && !command.startsWith("AT")) "BUS ERROR" else car.respond(command)
                }
            val (session, link) = connect(transport)
            val steps = mutableSetOf<ScanStep>()
            val scanner = VehicleScanner(session, link) { steps += it.step }

            assertThat(scanner.run()).isTrue()
            assertThat(steps).contains(ScanStep.SAMPLES)
            assertThat(transport.sentCommands.filter { it.startsWith("21") }.size).isAtMost(3)
            assertThat(transport.sentCommands.last { it.startsWith("ATSH") }).isEqualTo("ATSHC233F1")
        }

    /** Otherwise the next live reading would come with headers, or go to one ECU only. */
    @Test
    fun `restores the adapter when cancelled halfway`() =
        runTest {
            for ((step, restored) in listOf(ScanStep.ECUS to "ATH0", ScanStep.MAKER_DATA to "ATSHC233F1")) {
                val transport = DemoVehicle().transport()
                val (_, link) = connect(transport)
                val hold = CompletableDeferred<Unit>()
                val slow =
                    ElmSession(
                        object : ObdTransport by transport {
                            override suspend fun write(data: ByteArray) {
                                transport.write(data)
                                val command = String(data).trim()
                                val isTarget =
                                    if (step == ScanStep.ECUS) {
                                        command == "0100" && transport.sentCommands.contains("ATH1")
                                    } else {
                                        command == "2101"
                                    }
                                if (isTarget) hold.complete(Unit).also { awaitCancellation() }
                            }
                        },
                    )
                val job = launch { VehicleScanner(slow, link).run() }
                hold.await()
                job.cancel()
                job.join()

                assertWithMessage(step.name).that(transport.sentCommands.last()).isEqualTo(restored)
            }
        }

    @Test
    fun `a file survives saving and loading`() =
        runTest {
            val capture = scan(DemoVehicle().transport())

            assertThat(VehicleCapture.fromJson(capture.toJson())).isEqualTo(capture)
            assertThat(VehicleCapture.fromJson("{}")).isNull()
            assertThat(VehicleCapture.fromJson("not json")).isNull()
            assertThat(VehicleCapture.fromJson(capture.copy(format = 99).toJson())).isNull()
        }

    /** The point of the file: a captured car can be scanned, polled and tested again without the car. */
    @Test
    fun `a captured car can be replayed`() =
        runTest {
            for (capture in listOf(scan(DemoVehicle().transport()), scan(canCar()))) {
                val replayed = scan(CaptureReplay(capture).transport())

                assertThat(replayed.ecus).isEqualTo(capture.ecus)
                assertThat(replayed.protocol).isEqualTo(capture.protocol)
                assertThat(replayed.exchanges).isEqualTo(capture.exchanges)
            }
        }

    @Test
    fun `a recorder refuses to send a command that isn't on the list`() {
        val recorder = ExchangeRecorder(clock = { 0L })
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                recorder.ask(ElmSession(DemoVehicle().transport()), ScanStep.CODES, "04")
            }
        }
    }

    /** Two control units on 11-bit CAN; the engine unit speaks UDS, the gearbox unit KWP2000-style blocks. */
    private fun canCar(): ScriptedTransport {
        var headers = false
        var target = "7DF"
        return ScriptedTransport { command ->
            when {
                command == "ATZ" -> "ELM327 v2.1"
                command == "ATDPN" -> "A6"
                command == "ATH1" || command == "ATH0" -> "OK".also { headers = command == "ATH1" }
                command.startsWith("ATSH") -> "OK".also { target = command.removePrefix("ATSH") }
                command.startsWith("AT") -> "OK"
                command == "0100" && headers -> "7E8 06 41 00 18 18 00 00\r7E9 06 41 00 08 08 00 00"
                command == "0100" -> "41 00 18 18 00 00\r41 00 08 08 00 00"
                command == "010C" -> "41 0C 1A F8"
                command == "22F187" && target != "7DF" -> "62 F1 87 31 32 33"
                command.startsWith("22") && target != "7DF" -> "7F 22 31"
                command.startsWith("21") && target == "7E0" -> "7F 21 11"
                command == "2110" && target == "7E1" -> "61 10 01 02"
                command.startsWith("21") && target == "7E1" -> "7F 21 12"
                else -> "NO DATA"
            }
        }
    }
}
