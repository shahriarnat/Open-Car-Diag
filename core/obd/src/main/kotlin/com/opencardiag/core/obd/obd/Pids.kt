package com.opencardiag.core.obd.obd

/**
 * One value of a standard SAE J1979 mode 01 parameter. Formulas use the data bytes A, B, ... that follow `41 <pid>`.
 * A PID that carries several values (a wideband sensor's lambda and voltage) has one definition per value.
 *
 * Kept as data so the UI, the poller and the tests all read the same table.
 *
 * @param key stable identifier, saved in the user's dashboard. A trailing `_b1` or `_b1s2` names the bank and sensor.
 */
data class PidDefinition(
    val pid: Int,
    val key: String,
    val unit: String,
    val dataBytes: Int,
    val min: Double,
    val max: Double,
    val formula: (IntArray) -> Double,
) {
    val requestCommand: String get() = fmt("01%02X", pid)
}

object Pids {
    val ENGINE_LOAD = percent(0x04, "engine_load")
    val COOLANT_TEMP = temperature(0x05, "coolant_temp")
    val SHORT_FUEL_TRIM_1 = trim(0x06, "stft_b1")
    val LONG_FUEL_TRIM_1 = trim(0x07, "ltft_b1")
    val INTAKE_MAP = PidDefinition(0x0B, "intake_map", "kPa", 1, 0.0, 255.0) { it[0].toDouble() }
    val ENGINE_RPM = word(0x0C, "engine_rpm", "rpm", 1 / 4.0)
    val VEHICLE_SPEED = PidDefinition(0x0D, "vehicle_speed", "km/h", 1, 0.0, 255.0) { it[0].toDouble() }
    val TIMING_ADVANCE = PidDefinition(0x0E, "timing_advance", "°", 1, -64.0, 63.5) { it[0] / 2.0 - 64 }
    val INTAKE_AIR_TEMP = temperature(0x0F, "intake_air_temp")
    val MAF = word(0x10, "maf", "g/s", 1 / 100.0)
    val THROTTLE = percent(0x11, "throttle")
    val O2_B1S1_VOLTAGE = oxygenVoltage(0x14, "b1s1")
    val RUN_TIME = word(0x1F, "run_time", "s", 1.0)
    val FUEL_LEVEL = percent(0x2F, "fuel_level")
    val BAROMETRIC = PidDefinition(0x33, "barometric", "kPa", 1, 0.0, 255.0) { it[0].toDouble() }
    val MODULE_VOLTAGE = word(0x42, "module_voltage", "V", 1 / 1000.0)
    val ABSOLUTE_LOAD = word(0x43, "absolute_load", "%", 100.0 / 255)
    val LAMBDA_COMMANDED = word(0x44, "lambda_commanded", "λ", 1 / 32768.0)
    val AMBIENT_TEMP = temperature(0x46, "ambient_temp")
    val OIL_TEMP = temperature(0x5C, "oil_temp")
    val FUEL_RATE = word(0x5E, "fuel_rate", "L/h", 1 / 20.0)

    /** Short-term and long-term fuel trims of both banks. */
    val fuelTrims = listOf(SHORT_FUEL_TRIM_1, LONG_FUEL_TRIM_1, trim(0x08, "stft_b2"), trim(0x09, "ltft_b2"))

    /**
     * Sensor positions in PID order for cars that describe their sensors with PID 13 (two banks of up to four), which
     * is nearly all of them; the rare four-bank layout of PID 1D numbers them differently.
     */
    private val SENSORS = listOf("b1s1", "b1s2", "b1s3", "b1s4", "b2s1", "b2s2", "b2s3", "b2s4")

    /** Every value the app can decode, in PID order. */
    val all: List<PidDefinition> =
        buildList {
            add(ENGINE_LOAD)
            add(COOLANT_TEMP)
            addAll(fuelTrims)
            add(PidDefinition(0x0A, "fuel_pressure", "kPa", 1, 0.0, 765.0) { it[0] * 3.0 })
            add(INTAKE_MAP)
            add(ENGINE_RPM)
            add(VEHICLE_SPEED)
            add(TIMING_ADVANCE)
            add(INTAKE_AIR_TEMP)
            add(MAF)
            add(THROTTLE)
            add(O2_B1S1_VOLTAGE)
            SENSORS.drop(1).forEachIndexed { i, sensor -> add(oxygenVoltage(0x15 + i, sensor)) }
            add(RUN_TIME)
            add(word(0x21, "mil_distance", "km", 1.0))
            add(word(0x22, "fuel_rail_vacuum", "kPa", 0.079))
            add(word(0x23, "fuel_rail_gauge", "kPa", 10.0))
            SENSORS.forEachIndexed { i, sensor ->
                add(lambda(0x24 + i, "lambda_$sensor"))
                add(PidDefinition(0x24 + i, "o2wide_$sensor", "V", 4, 0.0, 8.0) { (it[2] * 256 + it[3]) / 8192.0 })
            }
            add(percent(0x2C, "egr_commanded"))
            add(trim(0x2D, "egr_error"))
            add(percent(0x2E, "evap_purge"))
            add(FUEL_LEVEL)
            add(PidDefinition(0x30, "warmups_since_clear", "count", 1, 0.0, 255.0) { it[0].toDouble() })
            add(word(0x31, "distance_since_clear", "km", 1.0))
            add(PidDefinition(0x32, "evap_pressure", "Pa", 2, -8192.0, 8191.75) { signed(it[0], it[1]) / 4.0 })
            add(BAROMETRIC)
            SENSORS.forEachIndexed { i, sensor ->
                add(lambda(0x34 + i, "lambdawide_$sensor"))
                add(
                    PidDefinition(0x34 + i, "o2current_$sensor", "mA", 4, -128.0, 128.0) {
                        (it[2] * 256 + it[3]) / 256.0 - 128
                    },
                )
            }
            listOf("b1s1", "b2s1", "b1s2", "b2s2").forEachIndexed { i, position ->
                add(
                    PidDefinition(0x3C + i, "catalyst_temp_$position", "°C", 2, -40.0, 6513.5) {
                        (it[0] * 256 + it[1]) / 10.0 - 40
                    },
                )
            }
            add(MODULE_VOLTAGE)
            add(ABSOLUTE_LOAD)
            add(LAMBDA_COMMANDED)
            add(percent(0x45, "relative_throttle"))
            add(AMBIENT_TEMP)
            add(percent(0x47, "throttle_b"))
            add(percent(0x48, "throttle_c"))
            add(percent(0x49, "pedal_d"))
            add(percent(0x4A, "pedal_e"))
            add(percent(0x4B, "pedal_f"))
            add(percent(0x4C, "throttle_commanded"))
            add(word(0x4D, "mil_time", "min", 1.0))
            add(word(0x4E, "time_since_clear", "min", 1.0))
            add(percent(0x52, "ethanol"))
            add(word(0x53, "evap_absolute", "kPa", 1 / 200.0))
            add(PidDefinition(0x54, "evap_wide", "Pa", 2, -32768.0, 32767.0) { signed(it[0], it[1]).toDouble() })
            add(trim(0x55, "stftrear_b1"))
            add(trim(0x56, "ltftrear_b1"))
            add(trim(0x57, "stftrear_b2"))
            add(trim(0x58, "ltftrear_b2"))
            add(word(0x59, "fuel_rail_absolute", "kPa", 10.0))
            add(percent(0x5A, "relative_pedal"))
            add(percent(0x5B, "hybrid_battery"))
            add(OIL_TEMP)
            add(
                PidDefinition(0x5D, "injection_timing", "°", 2, -210.0, 301.99) {
                    (it[0] * 256 + it[1]) / 128.0 - 210
                },
            )
            add(FUEL_RATE)
            add(torque(0x61, "torque_demand"))
            add(torque(0x62, "torque_actual"))
            add(word(0x63, "torque_reference", "Nm", 1.0))
            add(torque(0x8E, "torque_friction"))
            add(word(0xA2, "cylinder_fuel", "mg", 1 / 32.0))
            add(
                PidDefinition(0xA6, "odometer", "km", 4, 0.0, 429_496_729.5) {
                    it.fold(0.0) { sum, byte -> sum * 256 + byte } / 10
                },
            )
        }

    private val byPid = all.groupBy { it.pid }

    /** Every value carried by [pid]; empty when the app can't decode it. */
    fun byPid(pid: Int): List<PidDefinition> = byPid[pid].orEmpty()

    /** `0100`, `0120`, `0140`, ... */
    fun supportedPidsCommand(base: Int): String = fmt("01%02X", base)

    /** Mode 02 request for [pid] of freeze frame [frame]: `020C00` is engine speed in frame 0. */
    fun freezeFrameCommand(
        pid: Int,
        frame: Int = 0,
    ): String = fmt("02%02X%02X", pid, frame)
}

private fun percent(
    pid: Int,
    key: String,
) = PidDefinition(pid, key, "%", 1, 0.0, 100.0) { it[0] * 100.0 / 255 }

/** 128 is zero: below it the ECU removes fuel, above it the ECU adds fuel. */
private fun trim(
    pid: Int,
    key: String,
) = PidDefinition(pid, key, "%", 1, -100.0, 99.2) { (it[0] - 128) * 100.0 / 128 }

private fun torque(
    pid: Int,
    key: String,
) = PidDefinition(pid, key, "%", 1, -125.0, 130.0) { it[0] - 125.0 }

private fun temperature(
    pid: Int,
    key: String,
) = PidDefinition(pid, key, "°C", 1, -40.0, 215.0) { it[0] - 40.0 }

private fun word(
    pid: Int,
    key: String,
    unit: String,
    scale: Double,
) = PidDefinition(pid, key, unit, 2, 0.0, 65_535 * scale) { (it[0] * 256 + it[1]) * scale }

private fun oxygenVoltage(
    pid: Int,
    sensor: String,
) = PidDefinition(pid, "o2_$sensor", "V", 2, 0.0, 1.275) { it[0] / 200.0 }

private fun lambda(
    pid: Int,
    key: String,
) = PidDefinition(pid, key, "λ", 4, 0.0, 2.0) { (it[0] * 256 + it[1]) / 32768.0 }

/** Two's complement value of two bytes. */
internal fun signed(
    high: Int,
    low: Int,
): Int = (high * 256 + low).toShort().toInt()
