package com.opencardiag.core.obd.transport

import com.opencardiag.core.obd.obd.fmt
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A simulated ELM327 + engine ECU for demo mode and tests: a K-Line (KWP2000) car with two stored codes, similar
 * to the older Iranian ECUs. Values change slightly on every request so live screens visibly update.
 *
 * @param driving repeats a short trip (city, highway, rolling to a stop) instead of standing with the engine idling.
 */
class DemoVehicle(
    private val driving: Boolean = false,
) {
    /** Reads per command, so each value drifts at its own pace however often it is polled. */
    private val reads = mutableMapOf<String, Int>()
    private var tick = 0
    private var codesCleared = false
    private var headersOn = false

    /** Advances whenever the speed is read, so speed, engine speed and pressure always belong together. */
    private var tripStep = 0

    fun respond(command: String): String {
        val cmd = command.uppercase().replace(" ", "")
        tick = reads.getOrDefault(cmd, 0)
        reads[cmd] = tick + 1
        if (driving) onTheRoad(cmd)?.let { return it }
        return when {
            cmd == "ATZ" -> "ELM327 v1.5"

            cmd == "ATDPN" -> "A5"

            // Pin 16 as the adapter measures it: a charging system around 14.1 V.
            cmd == "ATRV" -> fmt("%.1fV", (141 + wobble(2)) / 10.0)

            cmd == "ATH0" || cmd == "ATH1" -> "OK".also { headersOn = cmd == "ATH1" }

            cmd in STATIC_ANSWERS -> STATIC_ANSWERS.getValue(cmd)

            cmd.startsWith("AT") -> "OK"

            // Sent by the engine ECU (address 11) to the tester (F1).
            cmd == "0100" -> if (headersOn) "86 F1 11 41 00 BE 3E B8 11 80" else "41 00 BE 3E B8 11"

            // Clearing codes also resets the non-continuous monitors; before that only EVAP is still incomplete.
            cmd == "0101" -> if (codesCleared) "41 01 00 07 E5 E5" else "41 01 82 07 E5 04"

            cmd == "0104" -> hex(0x04, 60 + wobble(10))

            cmd == "0105" -> hex(0x05, 40 + 88 + wobble(2))

            cmd == "0106" -> hex(0x06, 128 + 3 + wobble(4))

            // Long-term fuel trim +12.5 %: running lean, so the demo shows an out-of-range value.
            cmd == "0107" -> hex(0x07, 128 + 16)

            cmd == "010B" -> hex(0x0B, 35 + wobble(5))

            cmd == "010C" -> rpm(820 + wobble(60))

            cmd == "010D" -> hex(0x0D, 0)

            cmd == "010E" -> hex(0x0E, 128 + 20 + wobble(4))

            cmd == "010F" -> hex(0x0F, 40 + 32 + wobble(1))

            cmd == "0111" -> hex(0x11, 4)

            cmd == "0114" -> fmt("41 14 %02X 80", 90 + wobble(60))

            cmd == "0115" -> fmt("41 15 %02X 80", 130 + wobble(6))

            cmd == "0142" -> fmt("41 42 37 %02X", 0x6E + wobble(10))

            cmd == "0902" -> DEMO_VIN_LINES.joinToString("\r")

            cmd.startsWith("02") -> freezeFrame(cmd)

            cmd == "03" -> if (codesCleared) "43 00 00 00 00 00 00" else "43 01 33 03 01 00 00"

            cmd == "07" -> "43 00 00 00 00 00 00".replaceFirst("43", "47")

            cmd == "04" -> "44".also { codesCleared = true }

            cmd.startsWith("1A") -> "7F 1A 12"

            // A made-up data block: engine speed, coolant temperature, battery voltage.
            cmd == "2101" -> fmt("61 01 %04X %02X %02X", (820 + wobble(60)) * 4, 128 + wobble(2), 141 + wobble(2))

            cmd.startsWith("21") -> "7F 21 12"

            else -> "NO DATA"
        }
    }

    /** Answers that depend on how the car is driven; null for all others. */
    private fun onTheRoad(cmd: String): String? {
        if (cmd == "010D") tripStep++
        val now = roadState(tripStep % TRIP.last().step)
        return when (cmd) {
            // The ECU stops injecting while the car pushes the engine: open loop "due to driving conditions".
            "0103" -> if (now.kpa <= 26 && now.rpm > 1200) "41 03 04 00" else "41 03 02 00"

            "0104" -> hex(0x04, (now.kpa - 12) * 255 / 89)

            "010B" -> hex(0x0B, now.kpa + wobble(1))

            "010C" -> rpm(now.rpm + wobble(20))

            "010D" -> hex(0x0D, now.kmh)

            "0111" -> hex(0x11, 4 + (now.kpa - 33).coerceAtLeast(0) * 2)

            else -> null
        }
    }

    private fun roadState(step: Int): RoadState {
        val next = TRIP.first { it.step > step }
        val from = TRIP.last { it.step <= step }
        val part = (step - from.step).toDouble() / (next.step - from.step)

        fun between(
            a: Int,
            b: Int,
        ) = (a + (b - a) * part).roundToInt()
        return RoadState(step, between(from.kmh, next.kmh), between(from.rpm, next.rpm), between(from.kpa, next.kpa))
    }

    private data class RoadState(
        val step: Int,
        val kmh: Int,
        val rpm: Int,
        val kpa: Int,
    )

    /** A slow wave within ±[range], so values drift like a real idling engine instead of jumping on every read. */
    private fun wobble(range: Int): Int = (range * sin(tick * WAVE_STEP)).roundToInt()

    private fun hex(
        pid: Int,
        value: Int,
    ): String = fmt("41 %02X %02X", pid, value.coerceIn(0, 255))

    private fun rpm(value: Int): String {
        val raw = value * 4
        return fmt("41 0C %02X %02X", raw shr 8, raw and 0xFF)
    }

    /**
     * Frame 0, stored with P0133 at 2350 rpm and 62 km/h. Clearing codes erases it, as on a real ECU. Advertises
     * PIDs 02, 04, 05, 0B, 0C, 0D, 0F and 11.
     */
    private fun freezeFrame(cmd: String): String =
        when {
            cmd == "020200" -> if (codesCleared) "42 02 00 00 00" else "42 02 00 01 33"
            codesCleared -> "NO DATA"
            cmd == "020000" -> "42 00 00 58 3A 80 00"
            cmd == "020400" -> "42 04 00 B3"
            cmd == "020500" -> "42 05 00 87"
            cmd == "020B00" -> "42 0B 00 2D"
            cmd == "020C00" -> "42 0C 00 24 B8"
            cmd == "020D00" -> "42 0D 00 3E"
            cmd == "020F00" -> "42 0F 00 4E"
            cmd == "021100" -> "42 11 00 40"
            else -> "NO DATA"
        }

    fun transport(chunkSize: Int = 8): ScriptedTransport = ScriptedTransport(chunkSize) { respond(it) }

    private companion object {
        const val WAVE_STEP = 0.1

        /** Pull away, city, highway, coast down in gear, stop at a light. About 100 s at four reads per second. */
        val TRIP =
            listOf(
                RoadState(step = 0, kmh = 0, rpm = 820, kpa = 33),
                RoadState(step = 10, kmh = 0, rpm = 820, kpa = 33),
                RoadState(step = 14, kmh = 5, rpm = 1600, kpa = 65),
                RoadState(step = 50, kmh = 50, rpm = 2400, kpa = 70),
                RoadState(step = 56, kmh = 50, rpm = 1900, kpa = 42),
                RoadState(step = 120, kmh = 52, rpm = 1950, kpa = 42),
                RoadState(step = 126, kmh = 55, rpm = 2300, kpa = 75),
                RoadState(step = 166, kmh = 90, rpm = 2900, kpa = 70),
                RoadState(step = 172, kmh = 90, rpm = 2500, kpa = 48),
                RoadState(step = 270, kmh = 90, rpm = 2500, kpa = 48),
                RoadState(step = 274, kmh = 88, rpm = 2450, kpa = 25),
                RoadState(step = 320, kmh = 30, rpm = 1300, kpa = 25),
                RoadState(step = 326, kmh = 28, rpm = 950, kpa = 32),
                RoadState(step = 346, kmh = 0, rpm = 820, kpa = 33),
                RoadState(step = 410, kmh = 0, rpm = 820, kpa = 33),
            )

        /** Answers that never change. K-Line style: long mode 09 answers are split into numbered lines. */
        val STATIC_ANSWERS =
            mapOf(
                "ATI" to "ELM327 v1.5",
                "ATDP" to "AUTO, ISO 14230-4 (KWP FAST)",
                "STI" to "?",
                "0103" to "41 03 02 00",
                // Two oxygen sensors: bank 1, before and after the catalyst.
                "0113" to "41 13 03",
                "011C" to "41 1C 06",
                "0120" to "41 20 80 00 00 01",
                "0121" to "41 21 00 2F",
                "0140" to "41 40 C0 00 80 00",
                "0141" to "41 41 00 07 E5 04",
                "0151" to "41 51 01",
                // Oxygen sensor tests: both sensors, then response times and voltages.
                "050001" to "45 00 01 0F 00 00 00",
                "050501" to "45 05 01 0F 00 1E",
                "050601" to "45 06 01 11 00 1E",
                "050701" to "45 07 01 14 00 28",
                "050801" to "45 08 01 A0 78 FF",
                "050002" to "45 00 02 03 00 00 00",
                "050702" to "45 07 02 12 00 28",
                "050802" to "45 08 02 5A 78 FF",
                "0600" to "46 00 FF C0 00 00 00",
                "0601" to "46 01 81 00 3C 00 14",
                "0602" to "46 02 02 00 12 00 30",
                "0800" to "48 00 FF 80 00 00 00",
                "08010000000000" to "48 01 00 00 00 00 00",
                "0900" to "49 00 01 FF C0 00 00",
                "0904" to "49 04 01 44 45 4D 4F\r49 04 02 2D 43 41 4C\r49 04 03 2D 31 30 30\r49 04 04 00 00 00 00",
                "0906" to "49 06 01 1A 2B 3C 4D",
                "0908" to
                    listOf("00 78 01 5E", "00 50 00 6E", "00 00 00 00", "00 5F 00 6E", "00 00 00 00")
                        .plus(listOf("00 00 00 00", "00 00 00 00", "00 0C 00 3C"))
                        .mapIndexed { i, data -> fmt("49 08 %02X %s", i + 1, data) }
                        .joinToString("\r"),
                "090A" to
                    listOf("45 43 4D 00", "2D 45 6E 67", "69 6E 65 43", "6F 6E 74 72", "6F 6C 00 00")
                        .mapIndexed { i, data -> fmt("49 0A %02X %s", i + 1, data) }
                        .joinToString("\r"),
                "1A80" to "5A 80 44 45 4D 4F 20 45 43 55",
                "1A90" to "5A 90 4E 41 41 39 39 39 39 39 39 39 39 39 39 39 39 39 39",
                "1800FF00" to "58 01 01 33 E0",
            )

        /** K-Line style VIN answer for the obviously fake VIN `NAA99999999999999`. */
        val DEMO_VIN_LINES =
            listOf(
                "49 02 01 00 00 00 4E",
                "49 02 02 41 41 39 39",
                "49 02 03 39 39 39 39",
                "49 02 04 39 39 39 39",
                "49 02 05 39 39 39 39",
            )
    }
}
