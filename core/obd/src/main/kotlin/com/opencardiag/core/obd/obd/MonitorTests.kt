package com.opencardiag.core.obd.obd

/** What a self-test result is about. */
enum class MonitorSubject {
    OXYGEN_SENSOR,
    CATALYST,
    EGR,
    VALVE_TIMING,
    EVAPORATIVE,
    PURGE,
    OXYGEN_SENSOR_HEATER,
    HEATED_CATALYST,
    SECONDARY_AIR,
    FUEL_SYSTEM,
    BOOST_PRESSURE,
    NOX,
    MISFIRE,
    PARTICULATE_FILTER,

    /** A manufacturer-defined test; only its numbers are known. */
    OTHER,
}

/**
 * One result the ECU stored for an on-board self-test (mode 06, or mode 05 for oxygen sensors on older cars).
 *
 * @param position bank/sensor (`B1S2`), cylinder (`#3`) or component number; null when there is only one.
 * @param testId the standard or manufacturer test number.
 * @param unit null when the ECU's scaling isn't in the standard table: the numbers are then raw.
 */
data class MonitorTest(
    val subject: MonitorSubject,
    val position: String?,
    val testId: Int,
    val value: Double,
    val min: Double?,
    val max: Double?,
    val unit: String?,
) {
    val passed: Boolean get() = (min == null || value >= min) && (max == null || value <= max)
}

object MonitorTestDecoder {
    private const val MODE_05_RESPONSE = 0x45
    private const val MODE_06_RESPONSE = 0x46
    private const val CAN_RESULT_BYTES = 9
    private const val K_LINE_PAYLOAD_BYTES = 7

    /** Mode 05 tests 01–04 are the thresholds used by the others, not results. */
    private const val LAST_CONSTANT_TEST = 0x04
    private const val LAST_STANDARD_TEST = 0x0A

    /** Mode 06 on CAN: `46` then, per test, `<monitor> <test> <scaling> <value> <min> <max>` with 16-bit numbers. */
    fun decodeCan(payloads: List<ByteArray>): List<MonitorTest> =
        payloads
            .filter { it.isNotEmpty() && it[0].u() == MODE_06_RESPONSE }
            .flatMap { payload ->
                payload
                    .drop(1)
                    .map { it.u() }
                    .chunked(CAN_RESULT_BYTES)
                    .filter { it.size == CAN_RESULT_BYTES }
            }.map { d ->
                val (subject, position) = monitor(d[0])
                val scaling = Scaling.of(d[2])
                MonitorTest(
                    subject = subject,
                    position = position,
                    testId = d[1],
                    value = scaling.apply(d[3], d[4]),
                    min = scaling.apply(d[5], d[6]),
                    max = scaling.apply(d[7], d[8]),
                    unit = scaling.unit,
                )
            }

    /**
     * Mode 06 before CAN: `46 <test> <component> <value> <limit>`. Bit 7 of the component byte says whether the limit
     * is a minimum. Tests, components and units are up to the manufacturer.
     *
     * @param hasStandardIds this ECU is known to number its tests like the monitors on CAN; the component then tells
     *   the tests of one monitor apart.
     */
    fun decodeKLine(
        payloads: List<ByteArray>,
        hasStandardIds: Boolean = false,
    ): List<MonitorTest> =
        payloads
            .filter { it.size == K_LINE_PAYLOAD_BYTES && it[0].u() == MODE_06_RESPONSE }
            // Some ECUs fill up their last line with an all-zero result.
            .filter { p -> p.drop(2).any { it.u() != 0 } }
            .map { p ->
                val test = p[1].u()
                val component = p[2].u() and 0x7F
                val limit = (p[5].u() * 256 + p[6].u()).toDouble()
                val isMinimum = p[2].u() and 0x80 != 0
                val (subject, position) =
                    if (hasStandardIds) monitor(test) else MonitorSubject.OTHER to component.toString()
                MonitorTest(
                    subject = subject,
                    position = position,
                    testId = if (hasStandardIds) component else test,
                    value = (p[3].u() * 256 + p[4].u()).toDouble(),
                    min = limit.takeIf { isMinimum },
                    max = limit.takeUnless { isMinimum },
                    unit = null,
                )
            }

    /** Mode 05: `45 <test> <sensor> <value> [<min> <max>]`. The constants (tests 01–04) are left out. */
    fun decodeOxygenSensor(payloads: List<ByteArray>): List<MonitorTest> =
        payloads.mapNotNull { p ->
            val isResult = p.size >= 4 && p[0].u() == MODE_05_RESPONSE
            val test = if (isResult) p[1].u() else 0
            if (test !in LAST_CONSTANT_TEST + 1..LAST_STANDARD_TEST) return@mapNotNull null
            val (scale, unit) =
                when (test) {
                    0x05, 0x06 -> 0.004 to "s"
                    0x07, 0x08 -> 0.005 to "V"
                    else -> 0.04 to "s"
                }
            val hasLimits = p.size >= 6
            MonitorTest(
                subject = MonitorSubject.OXYGEN_SENSOR,
                position = sensorName(p[2].u()),
                testId = test,
                value = p[3].u() * scale,
                min = if (hasLimits) p[4].u() * scale else null,
                max = if (hasLimits) p[5].u() * scale else null,
                unit = unit,
            )
        }

    /** Mode 05 names a sensor by one bit, in the order of PID 13: `01` = B1S1 … `80` = B2S4. */
    private fun sensorName(bits: Int): String? {
        val index = bits.countTrailingZeroBits()
        return if (bits == 0 || index >= 8) null else "B${index / 4 + 1}S${index % 4 + 1}"
    }

    /** SAE J1979 monitor identifiers. */
    private fun monitor(id: Int): Pair<MonitorSubject, String?> =
        when (id) {
            in 0x01..0x10 -> MonitorSubject.OXYGEN_SENSOR to bankSensor(id - 0x01)
            in 0x21..0x24 -> MonitorSubject.CATALYST to "B${id - 0x20}"
            in 0x31..0x34 -> MonitorSubject.EGR to "B${id - 0x30}"
            in 0x35..0x38 -> MonitorSubject.VALVE_TIMING to "B${id - 0x34}"
            in 0x39..0x3C -> MonitorSubject.EVAPORATIVE to EVAP_LEAKS[id - 0x39]
            0x3D -> MonitorSubject.PURGE to null
            in 0x41..0x50 -> MonitorSubject.OXYGEN_SENSOR_HEATER to bankSensor(id - 0x41)
            in 0x61..0x64 -> MonitorSubject.HEATED_CATALYST to "B${id - 0x60}"
            in 0x71..0x74 -> MonitorSubject.SECONDARY_AIR to "#${id - 0x70}"
            in 0x81..0x84 -> MonitorSubject.FUEL_SYSTEM to "B${id - 0x80}"
            0x85, 0x86 -> MonitorSubject.BOOST_PRESSURE to "B${id - 0x84}"
            0x90, 0x91 -> MonitorSubject.NOX to "B${id - 0x8F}"
            0x98, 0x99 -> MonitorSubject.NOX to "B${id - 0x97}"
            0xA1 -> MonitorSubject.MISFIRE to null
            in 0xA2..0xAD -> MonitorSubject.MISFIRE to "#${id - 0xA1}"
            0xB0, 0xB1 -> MonitorSubject.PARTICULATE_FILTER to "B${id - 0xAF}"
            else -> MonitorSubject.OTHER to fmt("%02X", id)
        }

    private fun bankSensor(index: Int) = "B${index / 4 + 1}S${index % 4 + 1}"

    /** Leak sizes: a missing fuel cap, then 0.090", 0.040" and 0.020" holes. */
    private val EVAP_LEAKS = listOf(null, "2.3 mm", "1.0 mm", "0.5 mm")
}

/** SAE J1979 unit-and-scaling identifiers: 01–7F unsigned, 81–FE the signed versions. */
private class Scaling(val scale: Double, val unit: String?, val offset: Double = 0.0, val signed: Boolean = false) {
    fun apply(
        high: Int,
        low: Int,
    ): Double = (if (signed) signed(high, low) else high * 256 + low) * scale + offset

    companion object {
        /** Unknown identifiers give the raw number without a unit. */
        fun of(id: Int): Scaling = TABLE[id] ?: Scaling(1.0, unit = null, signed = id >= 0x80)

        private val TABLE: Map<Int, Scaling> =
            buildMap {
                fun unsigned(id: Int, scale: Double, unit: String?, offset: Double = 0.0) =
                    put(id, Scaling(scale, unit, offset))

                fun signed(id: Int, scale: Double, unit: String?) = put(id, Scaling(scale, unit, signed = true))

                unsigned(0x01, 1.0, null)
                unsigned(0x02, 0.1, null)
                unsigned(0x03, 0.01, null)
                unsigned(0x04, 0.001, null)
                unsigned(0x05, 0.0000305, null)
                unsigned(0x06, 0.000305, null)
                unsigned(0x07, 0.25, "rpm")
                unsigned(0x08, 0.01, "km/h")
                unsigned(0x09, 1.0, "km/h")
                unsigned(0x0A, 0.000122, "V")
                unsigned(0x0B, 0.001, "V")
                unsigned(0x0C, 0.01, "V")
                unsigned(0x0D, 0.00390625, "mA")
                unsigned(0x0E, 1.0, "mA")
                unsigned(0x0F, 10.0, "mA")
                unsigned(0x10, 0.001, "s")
                unsigned(0x11, 0.1, "s")
                unsigned(0x12, 1.0, "s")
                unsigned(0x13, 0.001, "Ω")
                unsigned(0x14, 1.0, "Ω")
                unsigned(0x15, 1000.0, "Ω")
                unsigned(0x16, 0.1, "°C", offset = -40.0)
                unsigned(0x17, 0.01, "kPa")
                unsigned(0x18, 0.0117, "kPa")
                unsigned(0x19, 0.079, "kPa")
                unsigned(0x1A, 1.0, "kPa")
                unsigned(0x1B, 10.0, "kPa")
                unsigned(0x1C, 0.01, "°")
                unsigned(0x1D, 0.5, "°")
                unsigned(0x1E, 0.0000305, "λ")
                unsigned(0x20, 0.00390625, null)
                unsigned(0x24, 1.0, "count")
                unsigned(0x25, 1.0, "km")
                unsigned(0x27, 0.01, "g/s")
                unsigned(0x28, 1.0, "g/s")
                unsigned(0x2F, 0.01, "%")
                unsigned(0x30, 0.001526, "%")
                unsigned(0x34, 1.0, "min")
                unsigned(0x35, 0.01, "s")
                signed(0x81, 1.0, null)
                signed(0x82, 0.1, null)
                signed(0x83, 0.01, null)
                signed(0x84, 0.001, null)
                signed(0x85, 0.0000305, null)
                signed(0x86, 0.000305, null)
                signed(0x8A, 0.000122, "V")
                signed(0x8B, 0.001, "V")
                signed(0x8C, 0.01, "V")
                signed(0x8D, 0.00390625, "mA")
                signed(0x8E, 1.0, "mA")
                signed(0x90, 0.001, "s")
                signed(0x96, 0.1, "°C")
                signed(0x9C, 0.01, "°")
                signed(0x9D, 0.5, "°")
                signed(0xAF, 0.01, "%")
                signed(0xB0, 0.003052, "%")
                signed(0xFC, 0.01, "kPa")
                signed(0xFD, 0.001, "kPa")
                signed(0xFE, 0.25, "Pa")
            }
    }
}
