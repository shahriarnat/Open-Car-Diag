package com.opencardiag.core.obd.log

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.elm.ElmTraffic
import com.opencardiag.core.obd.obd.Pids
import com.opencardiag.core.obd.transport.DemoVehicle
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TrafficLogTest {
    private var now = 1_000L
    private val clock = { now }

    @Test
    fun `demo session is logged verbatim with timings`() =
        runTest {
            val log = TrafficLog(clock)
            val session = ElmSession(DemoVehicle().transport(chunkSize = 3), listener = log)
            session.initialize()
            ObdClient(session).readPid(Pids.VEHICLE_SPEED)

            val text = log.render(listOf("app 1.0 (1)", "source demo"))
            assertThat(text.lines().take(3))
                .containsExactly("# Open-Car-Diag raw adapter log", "# app 1.0 (1)", "# source demo")
                .inOrder()
            assertThat(text).contains("[0] > ATZ")
            assertThat(text).contains("[0] < (0 ms)")
            assertThat(text).contains("> 010D")
            assertThat(text).contains("< 41 0D 00")
            assertThat(log.isEmpty).isFalse()
        }

    @Test
    fun `VIN answers are masked down to the WMI`() =
        runTest {
            val log = TrafficLog(clock)
            val session = ElmSession(DemoVehicle().transport(), listener = log)
            session.initialize()
            ObdClient(session).readVin()

            val text = log.render()
            assertThat(text).contains("> 0902")
            assertThat(text).contains("< [VIN hidden; WMI NAA]")
            assertThat(text).doesNotContain("NAA99999999999999")
            // No raw VIN bytes either.
            assertThat(text).doesNotContain("49 02")
        }

    @Test
    fun `VINs in manufacturer answers are hidden, calibration ids are not`() {
        val log = TrafficLog(clock)
        val vin = "4E 41 41 39 39 39 39 39 39 39 39 39 39 39 39 39 39"
        log.onTraffic(ElmTraffic.Received("1A90", "5A 90 $vin"))
        log.onTraffic(ElmTraffic.Received("22F190", "62 F1 90 $vin"))
        log.onTraffic(ElmTraffic.Received("21A0", "61 A0 00 $vin 00"))
        log.onTraffic(ElmTraffic.Received("0904", "49 04 01 $vin"))

        val answers = log.render().lines().filter { "] <" in it && "ms)" !in it }
        assertThat(answers.map { it.substringAfter("< ") })
            .containsExactly(
                "[VIN hidden; WMI NAA]",
                "[VIN hidden; WMI NAA]",
                "[VIN hidden; WMI NAA]",
                "49 04 01 $vin",
            ).inOrder()
    }

    @Test
    fun `unreadable VIN answers and late VIN answers are hidden too`() {
        val log = TrafficLog(clock)
        log.onTraffic(ElmTraffic.TimedOut("0902", "49 02 01 4E 41"))
        log.onTraffic(ElmTraffic.LateAnswer("09 02", "49 02 01 4E 41 41"))
        // A VIN answer that turns up under another command after a failed resync.
        log.onTraffic(ElmTraffic.Received("020200", "0: 49 02 01 4E 41 41\r1: 39 39 39"))

        val text = log.render()
        assertThat(text).contains("< [VIN answer hidden]")
        assertThat(text).doesNotContain("4E 41")
    }

    @Test
    fun `durations, timeouts and late answers`() {
        val log = TrafficLog(clock)
        log.onTraffic(ElmTraffic.Sent("010C"))
        now += 2_000
        log.onTraffic(ElmTraffic.TimedOut("010C", "41 0C"))
        now += 500
        log.onTraffic(ElmTraffic.LateAnswer("010C", "41 0C 1A F8\r\r"))
        log.onTraffic(ElmTraffic.Sent("010D"))
        now += 60
        log.onTraffic(ElmTraffic.Received("010D", "41 0D 3C\r\r"))
        log.onTraffic(ElmTraffic.Discarded("0105", ""))

        val body = log.render().lines().filter { it.startsWith("[") }
        assertThat(body)
            .containsExactly(
                "[0] > 010C",
                "[2000] ! timeout after 2000 ms; partial answer:",
                "[2000] < 41 0C",
                "[2500] ! late answer to 010C, discarded:",
                "[2500] < 41 0C 1A F8",
                "[2500] > 010D",
                "[2560] < (60 ms)",
                "[2560] < 41 0D 3C",
                "[2560] ! late answer to 0105 never completed, cleared:",
                "[2560] < (nothing)",
            ).inOrder()
    }

    @Test
    fun `unprintable bytes are escaped`() {
        val log = TrafficLog(clock)
        log.onTraffic(ElmTraffic.Received("ATZ", "\u0001ELM327 v1.5ÿ"))
        assertThat(log.render()).contains("< \\x01ELM327 v1.5\\xFF")
    }

    @Test
    fun `connection phase is never evicted, later traffic is a ring`() {
        val log = TrafficLog(clock, ringCapacity = 3)
        repeat(5) { log.note("connect $it") }
        log.markConnected()
        repeat(10) { log.note("live $it") }

        val notes =
            log
                .render()
                .lines()
                .filter { it.startsWith("[") }
                .map { it.substringAfter("] ") }
        assertThat(notes)
            .containsExactly(
                "# connect 0",
                "# connect 1",
                "# connect 2",
                "# connect 3",
                "# connect 4",
                "# connected; from here on only the newest 3 entries are kept",
                "# live 7",
                "# live 8",
                "# live 9",
            ).inOrder()
        assertThat(log.render()).contains("# … 7 older entries dropped …")
    }

    @Test
    fun `a runaway connection phase spills into the ring`() {
        val log = TrafficLog(clock, ringCapacity = 2, pinnedCapacity = 2)
        repeat(6) { log.note("n$it") }
        val notes =
            log
                .render()
                .lines()
                .filter { it.startsWith("[") }
                .map { it.substringAfter("] ") }
        assertThat(notes).containsExactly("# n0", "# n1", "# n4", "# n5").inOrder()
    }
}
