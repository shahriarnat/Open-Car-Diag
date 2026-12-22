package com.opencardiag.core.obd.obd

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class PidsTest {
    private fun decode(
        key: String,
        answer: String,
    ): Double? {
        val definition = Pids.all.single { it.key == key }
        return ObdDecoder.decodePid(definition, ObdFrames.payloads(listOf(answer)))?.value
    }

    /** Expected values worked out by hand from the SAE J1979 formulas. */
    @Test
    fun `every formula shape gives the standard value`() {
        val cases =
            listOf(
                Triple("stft_b2", "41 08 90", 12.5),
                Triple("fuel_pressure", "41 0A 64", 300.0),
                Triple("o2_b1s2", "41 15 5A FF", 0.45),
                Triple("o2_b2s4", "41 1B C8 80", 1.0),
                Triple("mil_distance", "41 21 01 00", 256.0),
                Triple("fuel_rail_vacuum", "41 22 03 E8", 79.0),
                Triple("fuel_rail_gauge", "41 23 01 F4", 5000.0),
                Triple("lambda_b1s1", "41 24 80 00 40 00", 1.0),
                Triple("o2wide_b1s1", "41 24 80 00 40 00", 2.0),
                Triple("egr_commanded", "41 2C 33", 20.0),
                Triple("egr_error", "41 2D 00", -100.0),
                Triple("evap_pressure", "41 32 FF FC", -1.0),
                Triple("lambdawide_b2s1", "41 38 40 00 80 00", 0.5),
                Triple("o2current_b2s1", "41 38 40 00 81 00", 1.0),
                Triple("catalyst_temp_b1s1", "41 3C 11 30", 400.0),
                Triple("catalyst_temp_b2s1", "41 3D 11 30", 400.0),
                Triple("absolute_load", "41 43 00 FF", 100.0),
                Triple("lambda_commanded", "41 44 80 00", 1.0),
                Triple("evap_wide", "41 54 FF 9C", -100.0),
                Triple("fuel_rail_absolute", "41 59 00 0A", 100.0),
                Triple("injection_timing", "41 5D 69 00", 0.0),
                Triple("fuel_rate", "41 5E 00 14", 1.0),
                Triple("torque_actual", "41 62 96", 25.0),
                Triple("torque_reference", "41 63 00 C8", 200.0),
                Triple("cylinder_fuel", "41 A2 00 40", 2.0),
                Triple("odometer", "41 A6 00 12 D6 87", 123456.7),
            )
        for ((key, answer, expected) in cases) {
            assertWithMessage(key).that(decode(key, answer)).isWithin(0.01).of(expected)
        }
    }

    @Test
    fun `short answers decode to nothing instead of crashing`() {
        for (definition in Pids.all) {
            val header = fmt("41%02X", definition.pid)
            for (bytes in 0 until definition.dataBytes) {
                assertWithMessage("%s with %s bytes", definition.key, bytes)
                    .that(decode(definition.key, header + "00".repeat(bytes)))
                    .isNull()
            }
        }
    }

    @Test
    fun `every value stays inside its declared range`() {
        for (definition in Pids.all) {
            for (byte in listOf(0x00, 0x7F, 0x80, 0xFF)) {
                val value = definition.formula(IntArray(definition.dataBytes) { byte })
                assertWithMessage("%s for byte %s", definition.key, byte).that(value).isAtLeast(definition.min - 0.01)
                assertWithMessage("%s for byte %s", definition.key, byte).that(value).isAtMost(definition.max + 0.5)
            }
        }
    }

    /** Dashboards are saved by key: renaming one would silently reset the user's choice. */
    @Test
    fun `keys are unique and the ones already saved on phones still exist`() {
        val keys = Pids.all.map { it.key }
        assertThat(keys).containsNoDuplicates()
        assertThat(keys).containsAtLeast(
            "engine_load",
            "coolant_temp",
            "stft_b1",
            "ltft_b1",
            "intake_map",
            "engine_rpm",
            "vehicle_speed",
            "timing_advance",
            "intake_air_temp",
            "maf",
            "throttle",
            "run_time",
            "fuel_level",
            "barometric",
            "module_voltage",
            "ambient_temp",
            "oil_temp",
        )
    }
}
