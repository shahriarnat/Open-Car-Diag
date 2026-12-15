package com.opencardiag.core.obd.transport

import com.opencardiag.core.obd.obd.fmt
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A simulated ELM327 + engine ECU for demo mode and tests: a K-Line (KWP2000) car with two stored codes, similar
 * to the older Iranian ECUs. Values change slightly on every request so live screens visibly update.
 */
class DemoVehicle {
    /** Reads per command, so each value drifts at its own pace however often it is polled. */
    private val reads = mutableMapOf<String, Int>()
    private var tick = 0
    private var codesCleared = false

    fun respond(command: String): String {
        val cmd = command.uppercase().replace(" ", "")
        tick = reads.getOrDefault(cmd, 0)
        reads[cmd] = tick + 1
        return when {
            cmd == "ATZ" -> "ELM327 v1.5"

            cmd == "ATDPN" -> "A5"

            // Pin 16 as the adapter measures it: a charging system around 14.1 V.
            cmd == "ATRV" -> fmt("%.1fV", (141 + wobble(2)) / 10.0)

            cmd.startsWith("AT") -> "OK"

            cmd == "0100" -> "41 00 BE 3E B8 11"

            cmd == "0120" -> "41 20 80 00 00 01"

            cmd == "0140" -> "41 40 40 00 00 00"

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

            cmd == "0142" -> fmt("41 42 37 %02X", 0x6E + wobble(10))

            cmd == "0902" -> DEMO_VIN_LINES.joinToString("\r")

            cmd.startsWith("02") -> freezeFrame(cmd)

            cmd == "03" -> if (codesCleared) "43 00 00 00 00 00 00" else "43 01 33 03 01 00 00"

            cmd == "07" -> "43 00 00 00 00 00 00".replaceFirst("43", "47")

            cmd == "04" -> "44".also { codesCleared = true }

            else -> "NO DATA"
        }
    }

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
