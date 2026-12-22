package com.opencardiag.core.obd.obd

/** The part or system a generic trouble code is about. */
enum class DtcPart {
    AIR_FLOW_SENSOR,
    MANIFOLD_PRESSURE_SENSOR,
    INTAKE_TEMP_SENSOR,
    COOLANT_TEMP_SENSOR,
    COOLANT_TEMP,
    THERMOSTAT,
    THROTTLE_SENSOR,
    THROTTLE_MOTOR,
    PEDAL_SENSOR,
    FUEL_TEMP_SENSOR,
    FUEL_RAIL_SENSOR,
    FUEL_RAIL_PRESSURE,
    OIL_TEMP_SENSOR,
    OIL_PRESSURE_SENSOR,
    OXYGEN_SENSOR,
    OXYGEN_SENSOR_HEATER,
    FUEL_MIXTURE,
    FUEL_MIXTURE_IDLE,
    FUEL_MIXTURE_REAR,
    INJECTOR,
    FUEL_PUMP,
    BOOST_PRESSURE,
    BOOST_SENSOR,
    ENGINE_SPEED,
    CYLINDER,
    CYLINDERS,
    KNOCK_SENSOR,
    CRANKSHAFT_SENSOR,
    CAMSHAFT_SENSOR,
    CAMSHAFT_TIMING,
    VALVE_TIMING_ACTUATOR,
    IGNITION_COIL,
    EGR,
    EGR_SENSOR,
    SECONDARY_AIR,
    CATALYST,
    EVAP_SYSTEM,
    PURGE_VALVE,
    VENT_VALVE,
    EVAP_PRESSURE_SENSOR,
    FUEL_LEVEL_SENSOR,
    EXHAUST_PRESSURE_SENSOR,
    COOLING_FAN,
    SPEED_SENSOR,
    IDLE_SPEED,
    AC_PRESSURE_SENSOR,
    AC_RELAY,
    STEERING_PRESSURE_SENSOR,
    SYSTEM_VOLTAGE,
    ECU,
    SENSOR_SUPPLY,
    ALTERNATOR,
    STARTER_RELAY,
    MAIN_RELAY,
    WARNING_LIGHT,
    TRANSMISSION,
    GEAR_SELECTOR_SENSOR,
    TRANSMISSION_TEMP_SENSOR,
    INPUT_SPEED_SENSOR,
    OUTPUT_SPEED_SENSOR,
    GEAR,
    CONVERTER_CLUTCH,
    PRESSURE_SOLENOID,
    SHIFT_SOLENOID,
    DATA_BUS,
    ABS_UNIT,
    STEERING_UNIT,
    BODY_UNIT,
    AIRBAG_UNIT,
    INSTRUMENT_CLUSTER,
}

/** What is wrong with it. */
enum class DtcFault {
    MALFUNCTION,
    CIRCUIT,
    RANGE,
    LOW,
    HIGH,
    INTERMITTENT,
    NO_SIGNAL,
    SLOW,
    NO_ACTIVITY,
    LEAN,
    RICH,
    BALANCE,
    MISFIRE,
    EFFICIENCY,
    FLOW_LOW,
    FLOW_HIGH,
    LEAK,
    TOO_LOW,
    TOO_HIGH,
    ADVANCED,
    RETARDED,
    CORRELATION,
    STUCK_OFF,
    STUCK_ON,
    WRONG_RATIO,
    INTERNAL,
    LOST,
}

/** The vehicle area named by the first digits of a generic code, for codes without a [DtcMeaning]. */
enum class DtcArea { FUEL_AIR, IGNITION, EMISSIONS, SPEED_IDLE, COMPUTER, TRANSMISSION, HYBRID }

/** @param position bank and sensor (`B1S1`), a number (cylinder, gear, unit) or a letter; null when there is one. */
data class DtcMeaning(val part: DtcPart, val position: String?, val fault: DtcFault)

/**
 * Meaning of the common generic (SAE J2012) codes, built from the standard's own regular pattern: a part followed by
 * its possible faults in a fixed order. Manufacturer-specific codes are deliberately absent, because their meaning
 * differs per ECU.
 */
object DtcMeanings {
    private val CIRCUIT_FAULTS =
        arrayOf(DtcFault.CIRCUIT, DtcFault.RANGE, DtcFault.LOW, DtcFault.HIGH, DtcFault.INTERMITTENT)

    private val SOLENOID_FAULTS =
        arrayOf(DtcFault.MALFUNCTION, DtcFault.STUCK_OFF, DtcFault.STUCK_ON, DtcFault.CIRCUIT, DtcFault.INTERMITTENT)

    private const val CYLINDERS = 12

    private val meanings: Map<String, DtcMeaning> =
        buildMap {
            fuelAndAir()
            oxygenSensors()
            ignition()
            emissions()
            speedAndElectrics()
            transmission()
            network()
        }

    /** Every code with a meaning. */
    val codes: Set<String> get() = meanings.keys

    fun of(code: DtcCode): DtcMeaning? = meanings[code.value]

    fun area(code: DtcCode): DtcArea? {
        if (code.system != DtcSystem.POWERTRAIN || code.isManufacturerSpecific) return null
        return when (code.value[2]) {
            '0', '1', '2' -> DtcArea.FUEL_AIR
            '3' -> DtcArea.IGNITION
            '4' -> DtcArea.EMISSIONS
            '5' -> DtcArea.SPEED_IDLE
            '6' -> DtcArea.COMPUTER
            '7', '8', '9' -> DtcArea.TRANSMISSION
            else -> DtcArea.HYBRID
        }
    }

    /** Codes [first], first + 1, … of [part], one per entry of [faults]. */
    private fun MutableMap<String, DtcMeaning>.series(
        first: Int,
        part: DtcPart,
        position: String?,
        vararg faults: DtcFault,
    ) = faults.forEachIndexed { i, fault -> put(fmt("P%04d", first + i), DtcMeaning(part, position, fault)) }

    private fun MutableMap<String, DtcMeaning>.fuelAndAir() {
        listOf(10, 20).forEachIndexed { i, first ->
            val bank = "B${i + 1}"
            val faults = arrayOf(DtcFault.CIRCUIT, DtcFault.ADVANCED, DtcFault.RETARDED)
            series(first, DtcPart.VALVE_TIMING_ACTUATOR, "$bank A", faults[0])
            series(first + 1, DtcPart.CAMSHAFT_TIMING, "$bank A", faults[1], faults[2])
            series(first + 3, DtcPart.VALVE_TIMING_ACTUATOR, "$bank B", faults[0])
            series(first + 4, DtcPart.CAMSHAFT_TIMING, "$bank B", faults[1], faults[2])
        }
        listOf("B1 A", "B1 B", "B2 A", "B2 B").forEachIndexed { i, position ->
            series(16 + i, DtcPart.CAMSHAFT_TIMING, position, DtcFault.CORRELATION)
        }
        series(87, DtcPart.FUEL_RAIL_PRESSURE, null, DtcFault.TOO_LOW, DtcFault.TOO_HIGH)
        series(100, DtcPart.AIR_FLOW_SENSOR, null, *CIRCUIT_FAULTS)
        series(105, DtcPart.MANIFOLD_PRESSURE_SENSOR, null, *CIRCUIT_FAULTS)
        series(110, DtcPart.INTAKE_TEMP_SENSOR, null, *CIRCUIT_FAULTS)
        series(115, DtcPart.COOLANT_TEMP_SENSOR, null, *CIRCUIT_FAULTS)
        series(120, DtcPart.THROTTLE_SENSOR, "A", *CIRCUIT_FAULTS)
        series(125, DtcPart.COOLANT_TEMP, null, DtcFault.TOO_LOW)
        series(128, DtcPart.THERMOSTAT, null, DtcFault.TOO_LOW)
        listOf(170 to "B1", 173 to "B2").forEach { (first, bank) ->
            series(first, DtcPart.FUEL_MIXTURE, bank, DtcFault.MALFUNCTION, DtcFault.LEAN, DtcFault.RICH)
        }
        series(180, DtcPart.FUEL_TEMP_SENSOR, "A", *CIRCUIT_FAULTS)
        series(185, DtcPart.FUEL_TEMP_SENSOR, "B", *CIRCUIT_FAULTS)
        series(190, DtcPart.FUEL_RAIL_SENSOR, null, *CIRCUIT_FAULTS)
        series(195, DtcPart.OIL_TEMP_SENSOR, null, *CIRCUIT_FAULTS)
        series(200, DtcPart.INJECTOR, null, DtcFault.CIRCUIT)
        for (cylinder in 1..CYLINDERS) {
            series(200 + cylinder, DtcPart.INJECTOR, "$cylinder", DtcFault.CIRCUIT)
            val first = 261 + (cylinder - 1) * 3
            series(first, DtcPart.INJECTOR, "$cylinder", DtcFault.LOW, DtcFault.HIGH)
            series(first + 2, DtcPart.CYLINDER, "$cylinder", DtcFault.BALANCE)
        }
        series(217, DtcPart.COOLANT_TEMP, null, DtcFault.TOO_HIGH)
        series(219, DtcPart.ENGINE_SPEED, null, DtcFault.TOO_HIGH)
        series(220, DtcPart.THROTTLE_SENSOR, "B", *CIRCUIT_FAULTS)
        series(225, DtcPart.THROTTLE_SENSOR, "C", *CIRCUIT_FAULTS)
        series(
            230,
            DtcPart.FUEL_PUMP,
            null,
            DtcFault.CIRCUIT,
            DtcFault.LOW,
            DtcFault.HIGH,
            DtcFault.INTERMITTENT,
        )
        series(234, DtcPart.BOOST_PRESSURE, null, DtcFault.TOO_HIGH)
        series(235, DtcPart.BOOST_SENSOR, "A", DtcFault.CIRCUIT, DtcFault.RANGE, DtcFault.LOW, DtcFault.HIGH)
        series(299, DtcPart.BOOST_PRESSURE, null, DtcFault.TOO_LOW)
        series(2096, DtcPart.FUEL_MIXTURE_REAR, "B1", DtcFault.LEAN, DtcFault.RICH)
        series(2098, DtcPart.FUEL_MIXTURE_REAR, "B2", DtcFault.LEAN, DtcFault.RICH)
        series(2100, DtcPart.THROTTLE_MOTOR, null, DtcFault.CIRCUIT, DtcFault.RANGE, DtcFault.LOW, DtcFault.HIGH)
        series(2122, DtcPart.PEDAL_SENSOR, "D", DtcFault.LOW, DtcFault.HIGH)
        series(2127, DtcPart.PEDAL_SENSOR, "E", DtcFault.LOW, DtcFault.HIGH)
        series(2135, DtcPart.THROTTLE_SENSOR, "A/B", DtcFault.CORRELATION)
        series(2138, DtcPart.PEDAL_SENSOR, "D/E", DtcFault.CORRELATION)
        series(2187, DtcPart.FUEL_MIXTURE_IDLE, "B1", DtcFault.LEAN, DtcFault.RICH)
        series(2189, DtcPart.FUEL_MIXTURE_IDLE, "B2", DtcFault.LEAN, DtcFault.RICH)
    }

    private fun MutableMap<String, DtcMeaning>.oxygenSensors() {
        val heaters = listOf(30 to "B1S1", 36 to "B1S2", 42 to "B1S3", 50 to "B2S1", 56 to "B2S2", 62 to "B2S3")
        for ((first, sensor) in heaters) {
            series(first, DtcPart.OXYGEN_SENSOR_HEATER, sensor, DtcFault.CIRCUIT, DtcFault.LOW, DtcFault.HIGH)
        }
        val sensors = listOf(130 to "B1S1", 136 to "B1S2", 142 to "B1S3", 150 to "B2S1", 156 to "B2S2", 162 to "B2S3")
        for ((first, sensor) in sensors) {
            series(
                first,
                DtcPart.OXYGEN_SENSOR,
                sensor,
                DtcFault.CIRCUIT,
                DtcFault.LOW,
                DtcFault.HIGH,
                DtcFault.SLOW,
                DtcFault.NO_ACTIVITY,
            )
            series(first + 5, DtcPart.OXYGEN_SENSOR_HEATER, sensor, DtcFault.CIRCUIT)
        }
        // "Signal biased/stuck lean" and "rich".
        val stuck = listOf(2195 to "B1S1", 2197 to "B2S1", 2270 to "B1S2", 2272 to "B2S2")
        for ((first, sensor) in stuck) series(first, DtcPart.OXYGEN_SENSOR, sensor, DtcFault.LEAN, DtcFault.RICH)
    }

    private fun MutableMap<String, DtcMeaning>.ignition() {
        series(300, DtcPart.CYLINDERS, null, DtcFault.MISFIRE)
        series(325, DtcPart.KNOCK_SENSOR, "1", *CIRCUIT_FAULTS)
        series(330, DtcPart.KNOCK_SENSOR, "2", *CIRCUIT_FAULTS)
        series(335, DtcPart.CRANKSHAFT_SENSOR, "A", *CIRCUIT_FAULTS)
        series(340, DtcPart.CAMSHAFT_SENSOR, "B1 A", *CIRCUIT_FAULTS)
        series(345, DtcPart.CAMSHAFT_SENSOR, "B2 A", *CIRCUIT_FAULTS)
        series(350, DtcPart.IGNITION_COIL, null, DtcFault.CIRCUIT)
        for (cylinder in 1..CYLINDERS) {
            series(300 + cylinder, DtcPart.CYLINDER, "$cylinder", DtcFault.MISFIRE)
            series(350 + cylinder, DtcPart.IGNITION_COIL, "$cylinder", DtcFault.CIRCUIT)
            series(2300 + (cylinder - 1) * 3, DtcPart.IGNITION_COIL, "$cylinder", DtcFault.LOW, DtcFault.HIGH)
        }
        series(365, DtcPart.CAMSHAFT_SENSOR, "B1 B", *CIRCUIT_FAULTS)
        series(385, DtcPart.CRANKSHAFT_SENSOR, "B", *CIRCUIT_FAULTS)
        series(390, DtcPart.CAMSHAFT_SENSOR, "B2 B", *CIRCUIT_FAULTS)
    }

    private fun MutableMap<String, DtcMeaning>.emissions() {
        series(
            400,
            DtcPart.EGR,
            null,
            DtcFault.MALFUNCTION,
            DtcFault.FLOW_LOW,
            DtcFault.FLOW_HIGH,
            DtcFault.CIRCUIT,
            DtcFault.RANGE,
        )
        series(405, DtcPart.EGR_SENSOR, "A", DtcFault.LOW, DtcFault.HIGH)
        series(407, DtcPart.EGR_SENSOR, "B", DtcFault.LOW, DtcFault.HIGH)
        series(410, DtcPart.SECONDARY_AIR, null, DtcFault.MALFUNCTION, DtcFault.MALFUNCTION, DtcFault.CIRCUIT)
        listOf(420 to "B1", 430 to "B2").forEach { (first, bank) ->
            series(first, DtcPart.CATALYST, bank, *Array(4) { DtcFault.EFFICIENCY })
        }
        series(440, DtcPart.EVAP_SYSTEM, null, DtcFault.MALFUNCTION, DtcFault.MALFUNCTION, DtcFault.LEAK)
        series(443, DtcPart.PURGE_VALVE, null, *Array(3) { DtcFault.CIRCUIT })
        series(446, DtcPart.VENT_VALVE, null, *Array(4) { DtcFault.CIRCUIT })
        series(450, DtcPart.EVAP_PRESSURE_SENSOR, null, *CIRCUIT_FAULTS)
        series(455, DtcPart.EVAP_SYSTEM, null, *Array(3) { DtcFault.LEAK })
        series(460, DtcPart.FUEL_LEVEL_SENSOR, null, *CIRCUIT_FAULTS)
        series(470, DtcPart.EXHAUST_PRESSURE_SENSOR, null, *CIRCUIT_FAULTS)
        for (fan in 1..3) series(479 + fan, DtcPart.COOLING_FAN, "$fan", DtcFault.CIRCUIT)
        series(691, DtcPart.COOLING_FAN, "1", DtcFault.LOW, DtcFault.HIGH)
        series(693, DtcPart.COOLING_FAN, "2", DtcFault.LOW, DtcFault.HIGH)
    }

    private fun MutableMap<String, DtcMeaning>.speedAndElectrics() {
        val fourFaults = arrayOf(DtcFault.CIRCUIT, DtcFault.RANGE, DtcFault.LOW, DtcFault.HIGH)
        val circuitLowHigh = arrayOf(DtcFault.CIRCUIT, DtcFault.LOW, DtcFault.HIGH)
        series(
            500,
            DtcPart.SPEED_SENSOR,
            null,
            DtcFault.CIRCUIT,
            DtcFault.RANGE,
            DtcFault.LOW,
            DtcFault.INTERMITTENT,
        )
        series(505, DtcPart.IDLE_SPEED, null, DtcFault.MALFUNCTION, DtcFault.TOO_LOW, DtcFault.TOO_HIGH)
        series(520, DtcPart.OIL_PRESSURE_SENSOR, null, *fourFaults)
        series(530, DtcPart.AC_PRESSURE_SENSOR, null, *fourFaults)
        series(550, DtcPart.STEERING_PRESSURE_SENSOR, null, *CIRCUIT_FAULTS)
        series(
            560,
            DtcPart.SYSTEM_VOLTAGE,
            null,
            DtcFault.MALFUNCTION,
            DtcFault.INTERMITTENT,
            DtcFault.TOO_LOW,
            DtcFault.TOO_HIGH,
        )
        series(600, DtcPart.DATA_BUS, null, DtcFault.MALFUNCTION)
        series(601, DtcPart.ECU, null, *Array(7) { DtcFault.INTERNAL })
        series(615, DtcPart.STARTER_RELAY, null, *circuitLowHigh)
        series(620, DtcPart.ALTERNATOR, null, *Array(3) { DtcFault.CIRCUIT })
        series(627, DtcPart.FUEL_PUMP, "A", *circuitLowHigh)
        series(641, DtcPart.SENSOR_SUPPLY, "A", *circuitLowHigh)
        series(645, DtcPart.AC_RELAY, null, *circuitLowHigh)
        series(650, DtcPart.WARNING_LIGHT, null, DtcFault.CIRCUIT)
        series(651, DtcPart.SENSOR_SUPPLY, "B", *circuitLowHigh)
        series(685, DtcPart.MAIN_RELAY, null, *circuitLowHigh)
    }

    private fun MutableMap<String, DtcMeaning>.transmission() {
        val speedFaults = arrayOf(DtcFault.CIRCUIT, DtcFault.RANGE, DtcFault.NO_SIGNAL, DtcFault.INTERMITTENT)
        series(700, DtcPart.TRANSMISSION, null, DtcFault.MALFUNCTION, DtcFault.RANGE, DtcFault.CIRCUIT)
        series(705, DtcPart.GEAR_SELECTOR_SENSOR, null, *CIRCUIT_FAULTS)
        series(710, DtcPart.TRANSMISSION_TEMP_SENSOR, null, *CIRCUIT_FAULTS)
        series(715, DtcPart.INPUT_SPEED_SENSOR, null, *speedFaults)
        series(720, DtcPart.OUTPUT_SPEED_SENSOR, null, *speedFaults)
        series(730, DtcPart.TRANSMISSION, null, DtcFault.WRONG_RATIO)
        listOf("1", "2", "3", "4", "5", "R").forEachIndexed { i, gear ->
            series(731 + i, DtcPart.GEAR, gear, DtcFault.WRONG_RATIO)
        }
        series(740, DtcPart.CONVERTER_CLUTCH, null, *SOLENOID_FAULTS)
        series(745, DtcPart.PRESSURE_SOLENOID, "A", *SOLENOID_FAULTS)
        listOf("A", "B", "C", "D", "E").forEachIndexed { i, solenoid ->
            series(750 + i * 5, DtcPart.SHIFT_SOLENOID, solenoid, *SOLENOID_FAULTS)
        }
    }

    private fun MutableMap<String, DtcMeaning>.network() {
        put("U0001", DtcMeaning(DtcPart.DATA_BUS, "CAN", DtcFault.MALFUNCTION))
        put("U0073", DtcMeaning(DtcPart.DATA_BUS, "A", DtcFault.MALFUNCTION))
        mapOf(
            "U0100" to DtcPart.ECU,
            "U0101" to DtcPart.TRANSMISSION,
            "U0121" to DtcPart.ABS_UNIT,
            "U0131" to DtcPart.STEERING_UNIT,
            "U0140" to DtcPart.BODY_UNIT,
            "U0151" to DtcPart.AIRBAG_UNIT,
            "U0155" to DtcPart.INSTRUMENT_CLUSTER,
        ).forEach { (code, part) -> put(code, DtcMeaning(part, null, DtcFault.LOST)) }
    }
}
