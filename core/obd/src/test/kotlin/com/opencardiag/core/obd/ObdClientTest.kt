package com.opencardiag.core.obd

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.elm.ElmResponse
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.obd.Pids
import com.opencardiag.core.obd.obd.ReadinessMonitor
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.transport.ScriptedTransport
import com.opencardiag.core.obd.vehicle.IranianEcuCatalog
import com.opencardiag.core.obd.vehicle.ProtocolAttempt
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ObdClientTest {
    @Test
    fun `demo vehicle end to end over chunked transport`() =
        runTest {
            val session = ElmSession(DemoVehicle().transport(chunkSize = 3))
            assertThat(session.initialize()).isEqualTo("ELM327 V1.5")

            val client = ObdClient(session)
            val link = client.connect(IranianEcuCatalog.fallbackOrder)
            assertThat(link).isNotNull()
            assertThat(link!!.protocol).isEqualTo(ElmProtocol.ISO_14230_4_KWP_FAST)
            assertThat(link.supportedPids).containsAtLeast(0x0C, 0x0D, 0x21, 0x40, 0x42)

            val rpm = client.readPid(Pids.ENGINE_RPM) as ObdResult.Success
            assertThat(rpm.value.value).isWithin(60.0).of(820.0)
            assertThat(client.readPid(Pids.OIL_TEMP)).isEqualTo(ObdResult.NotSupported)
            val volts = client.readAdapterVoltage() as ObdResult.Success
            assertThat(volts.value).isWithin(0.3).of(14.1)

            val before = (client.readMonitorStatus() as ObdResult.Success).value
            assertThat(before.milOn).isTrue()
            assertThat(before.dtcCount).isEqualTo(2)
            assertThat(before.monitors.filterNot { it.complete }.map { it.monitor })
                .containsExactly(ReadinessMonitor.EVAPORATIVE_SYSTEM)
            val codes = client.readDtcs() as ObdResult.Success
            assertThat(codes.value.map { it.value }).containsExactly("P0133", "P0301").inOrder()
            assertThat(client.readVin()).isEqualTo(ObdResult.Success("NAA99999999999999"))

            assertThat(client.clearDtcs()).isEqualTo(ObdResult.Success(Unit))
            assertThat((client.readDtcs() as ObdResult.Success).value).isEmpty()
            val after = (client.readMonitorStatus() as ObdResult.Success).value
            assertThat(after.milOn).isFalse()
            assertThat(after.dtcCount).isEqualTo(0)
            // Clearing codes resets the drive-cycle monitors.
            assertThat(after.allComplete).isFalse()
        }

    @Test
    fun `falls back through protocols and resets a custom header`() =
        runTest {
            // Only answers on KWP fast init with the default header, after a failed attempt with ECU 0x11 header.
            var protocol = '0'
            var header: String? = null
            val transport =
                ScriptedTransport { cmd ->
                    when {
                        cmd == "ATZ" -> "ELM327 v1.5".also { header = null }
                        cmd.startsWith("ATSP") -> "OK".also { protocol = cmd.last() }
                        cmd.startsWith("ATSH") -> "OK".also { header = cmd.removePrefix("ATSH") }
                        cmd.startsWith("AT") -> "OK"
                        cmd == "0100" && protocol == '5' && header == null -> "41 00 80 00 00 00"
                        cmd == "0100" -> "UNABLE TO CONNECT"
                        else -> "NO DATA"
                    }
                }
            val session = ElmSession(transport)
            val client = ObdClient(session)
            val link =
                client.connect(
                    listOf(
                        ProtocolAttempt(ElmProtocol.ISO_15765_4_CAN_11BIT_500K, null),
                        ProtocolAttempt(ElmProtocol.ISO_14230_4_KWP_FAST, "81 11 F1"),
                        ProtocolAttempt(ElmProtocol.ISO_14230_4_KWP_FAST, null),
                    ),
                )
            assertThat(link).isEqualTo(EcuLink(ElmProtocol.ISO_14230_4_KWP_FAST, null, setOf(0x01)))
            // The custom header was set, then cleared by a re-init before the last attempt.
            val headerIndex = transport.sentCommands.indexOf("ATSH8111F1")
            assertThat(headerIndex).isAtLeast(0)
            assertThat(transport.sentCommands.subList(headerIndex, transport.sentCommands.size)).contains("ATZ")
        }

    @Test
    fun `commands stay ASCII on a Persian locale`() =
        runTest {
            val previous = java.util.Locale.getDefault()
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("fa-IR"))
            try {
                assertThat(Pids.ENGINE_RPM.requestCommand).isEqualTo("010C")
                assertThat(Pids.supportedPidsCommand(0x20)).isEqualTo("0120")
                assertThat(
                    com.opencardiag.core.obd.obd.DtcDecoder
                        .decode(0x01, 0x33)
                        ?.value,
                ).isEqualTo("P0133")
                val transport = DemoVehicle().transport()
                ObdClient(ElmSession(transport)).readPid(Pids.ENGINE_RPM)
                assertThat(transport.sentCommands.single()).isEqualTo("010C")
            } finally {
                java.util.Locale.setDefault(previous)
            }
        }

    @Test
    fun `no protocol works`() =
        runTest {
            val client =
                ObdClient(ElmSession(ScriptedTransport { if (it.startsWith("AT")) "OK" else "UNABLE TO CONNECT" }))
            assertThat(client.connect(IranianEcuCatalog.fallbackOrder)).isNull()
            assertThat(client.link).isNull()
        }

    @Test
    fun `silent adapter times out instead of hanging`() =
        runTest {
            val session = ElmSession(ScriptedTransport { null })
            assertThat(session.send("0100")).isEqualTo(ElmResponse.Timeout)
            assertThat(session.initialize()).isNull()
        }

    @Test
    fun `NO DATA for a dtc request means no codes`() =
        runTest {
            val client = ObdClient(ElmSession(ScriptedTransport { "NO DATA" }))
            assertThat(client.readDtcs(DtcKind.PENDING)).isEqualTo(ObdResult.Success(emptyList<Any>()))
        }

    @Test
    fun `catalog lookups`() {
        assertThat(IranianEcuCatalog.forVehicle("pride").map { it.id }).containsAtLeast("bosch_m797", "siemens_c1x")
        assertThat(IranianEcuCatalog.byId("ezu")!!.protocol.isCan).isTrue()
        assertThat(IranianEcuCatalog.profiles.map { it.id }.toSet()).hasSize(IranianEcuCatalog.profiles.size)
    }
}
