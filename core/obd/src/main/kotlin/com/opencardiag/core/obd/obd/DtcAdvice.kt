package com.opencardiag.core.obd.obd

import com.opencardiag.core.obd.obd.DtcCause as Cause
import com.opencardiag.core.obd.obd.DtcCheck as Check

/** How soon a fault needs attention. None of them means "safe to drive": a code can't tell that. */
enum class DtcUrgency { STOP, SOON, LATER }

/** What commonly causes a fault. */
enum class DtcCause {
    WIRING,
    SENSOR,
    DIRTY_AIR_SENSOR,
    AIR_FILTER,
    AIR_LEAK,
    DIRTY_THROTTLE,
    LOW_COOLANT,
    THERMOSTAT,
    WATER_PUMP,
    COOLING_FAN,
    HEAD_GASKET,
    FUEL_FILTER,
    FUEL_PUMP,
    PRESSURE_REGULATOR,
    INJECTOR,
    SPARK_PLUG,
    IGNITION_COIL,
    LOW_COMPRESSION,
    EXHAUST_LEAK,
    OXYGEN_SENSOR,
    CATALYST_WORN,
    LONG_MISFIRE,
    TIMING_SLIPPED,
    OLD_OIL,
    LOW_OIL,
    OIL_VALVE,
    BOOST_HOSE,
    WASTEGATE,
    EGR_SOOT,
    SECONDARY_AIR_PART,
    FUEL_CAP,
    EVAP_HOSE,
    EVAP_VALVE,
    RELAY_OR_FUSE,
    BATTERY,
    ALTERNATOR,
    SHORTED_SENSOR,
    BULB,
    ECU,
    SILENT_UNIT,
    GEAR_OIL,
    GEARBOX_VALVE,
    GEARBOX_WORN,
    OVER_REV,
}

/** What to do about it. */
enum class DtcCheck {
    FIX_OTHERS_FIRST,
    PLUG_AND_WIRES,
    COMPARE_LIVE,
    TEST_SENSOR,
    CHECK_AIR_FILTER,
    FIND_AIR_LEAK,
    CLEAN_AIR_SENSOR,
    CLEAN_THROTTLE,
    LET_COOL,
    CHECK_COOLANT,
    CHECK_FAN,
    CHECK_THERMOSTAT,
    CHECK_FUSES,
    MEASURE_FUEL_PRESSURE,
    TEST_INJECTOR,
    CHECK_PLUGS,
    SWAP_COIL,
    MEASURE_COMPRESSION,
    FIND_EXHAUST_LEAK,
    TEST_CATALYST,
    CHECK_TIMING,
    CHECK_OIL,
    MEASURE_OIL_PRESSURE,
    CHECK_HOSES,
    CLEAN_EGR,
    CHECK_FUEL_CAP,
    CHECK_EVAP_VALVE,
    MEASURE_VOLTAGE,
    UNPLUG_SENSORS,
    ECU_WORKSHOP,
    CHECK_GEAR_OIL,
    GEARBOX_WORKSHOP,
}

/** A danger while driving with the fault or while working on it. */
enum class DtcCaution { HOT_COOLANT, FUEL_UNDER_PRESSURE, FLASHING_LIGHT, OIL_LIGHT, FAN_STARTS, AIRBAG }

/**
 * General workshop advice for a group of related codes.
 *
 * @param causes most common first.
 * @param checks in the order to do them: free and easy ones first, parts last.
 */
enum class DtcAdvice(
    val urgency: DtcUrgency,
    val causes: List<Cause>,
    val checks: List<Check>,
    val caution: DtcCaution? = null,
) {
    SENSOR(
        DtcUrgency.SOON,
        listOf(Cause.WIRING, Cause.SENSOR),
        listOf(Check.PLUG_AND_WIRES, Check.COMPARE_LIVE, Check.TEST_SENSOR),
    ),
    MINOR_SENSOR(DtcUrgency.LATER, SENSOR.causes, SENSOR.checks),
    AIR_FLOW(
        DtcUrgency.SOON,
        listOf(Cause.DIRTY_AIR_SENSOR, Cause.WIRING, Cause.AIR_LEAK, Cause.SENSOR),
        listOf(
            Check.CHECK_AIR_FILTER,
            Check.PLUG_AND_WIRES,
            Check.FIND_AIR_LEAK,
            Check.CLEAN_AIR_SENSOR,
            Check.TEST_SENSOR,
        ),
    ),
    COOLANT_SENSOR(
        DtcUrgency.SOON,
        listOf(Cause.WIRING, Cause.SENSOR, Cause.LOW_COOLANT),
        listOf(Check.CHECK_COOLANT, Check.PLUG_AND_WIRES, Check.COMPARE_LIVE, Check.TEST_SENSOR),
        DtcCaution.HOT_COOLANT,
    ),
    OVERHEATING(
        DtcUrgency.STOP,
        listOf(Cause.LOW_COOLANT, Cause.COOLING_FAN, Cause.THERMOSTAT, Cause.WATER_PUMP, Cause.HEAD_GASKET),
        listOf(Check.LET_COOL, Check.CHECK_COOLANT, Check.CHECK_FAN, Check.CHECK_THERMOSTAT),
        DtcCaution.HOT_COOLANT,
    ),
    RUNS_COLD(
        DtcUrgency.LATER,
        listOf(Cause.THERMOSTAT, Cause.LOW_COOLANT, Cause.SENSOR),
        listOf(Check.CHECK_COOLANT, Check.COMPARE_LIVE, Check.CHECK_THERMOSTAT),
        DtcCaution.HOT_COOLANT,
    ),
    THROTTLE(
        DtcUrgency.SOON,
        listOf(Cause.WIRING, Cause.DIRTY_THROTTLE, Cause.SENSOR),
        listOf(Check.PLUG_AND_WIRES, Check.COMPARE_LIVE, Check.CLEAN_THROTTLE, Check.TEST_SENSOR),
    ),
    IDLE(
        DtcUrgency.SOON,
        listOf(Cause.DIRTY_THROTTLE, Cause.AIR_LEAK, Cause.WIRING),
        listOf(Check.FIND_AIR_LEAK, Check.CLEAN_THROTTLE, Check.PLUG_AND_WIRES),
    ),
    FUEL_SUPPLY(
        DtcUrgency.SOON,
        listOf(Cause.RELAY_OR_FUSE, Cause.WIRING, Cause.FUEL_FILTER, Cause.FUEL_PUMP),
        listOf(Check.CHECK_FUSES, Check.PLUG_AND_WIRES, Check.MEASURE_FUEL_PRESSURE),
        DtcCaution.FUEL_UNDER_PRESSURE,
    ),
    MIXTURE(
        DtcUrgency.SOON,
        listOf(Cause.AIR_LEAK, Cause.INJECTOR, Cause.OXYGEN_SENSOR),
        listOf(Check.FIX_OTHERS_FIRST, Check.FIND_AIR_LEAK, Check.COMPARE_LIVE, Check.MEASURE_FUEL_PRESSURE),
        DtcCaution.FUEL_UNDER_PRESSURE,
    ),
    LEAN(
        DtcUrgency.SOON,
        listOf(Cause.AIR_LEAK, Cause.DIRTY_AIR_SENSOR, Cause.FUEL_FILTER, Cause.FUEL_PUMP, Cause.INJECTOR),
        listOf(
            Check.FIX_OTHERS_FIRST,
            Check.FIND_AIR_LEAK,
            Check.CLEAN_AIR_SENSOR,
            Check.COMPARE_LIVE,
            Check.MEASURE_FUEL_PRESSURE,
        ),
        DtcCaution.FUEL_UNDER_PRESSURE,
    ),
    RICH(
        DtcUrgency.SOON,
        listOf(
            Cause.AIR_FILTER,
            Cause.EVAP_VALVE,
            Cause.INJECTOR,
            Cause.PRESSURE_REGULATOR,
            Cause.OXYGEN_SENSOR,
        ),
        listOf(
            Check.FIX_OTHERS_FIRST,
            Check.CHECK_AIR_FILTER,
            Check.CHECK_EVAP_VALVE,
            Check.COMPARE_LIVE,
            Check.MEASURE_FUEL_PRESSURE,
        ),
        DtcCaution.FUEL_UNDER_PRESSURE,
    ),
    INJECTOR(
        DtcUrgency.SOON,
        listOf(Cause.WIRING, Cause.INJECTOR, Cause.ECU),
        listOf(Check.PLUG_AND_WIRES, Check.TEST_INJECTOR),
        DtcCaution.FUEL_UNDER_PRESSURE,
    ),
    MISFIRE(
        DtcUrgency.SOON,
        listOf(Cause.SPARK_PLUG, Cause.IGNITION_COIL, Cause.INJECTOR, Cause.AIR_LEAK, Cause.LOW_COMPRESSION),
        listOf(Check.CHECK_PLUGS, Check.SWAP_COIL, Check.FIND_AIR_LEAK, Check.TEST_INJECTOR, Check.MEASURE_COMPRESSION),
        DtcCaution.FLASHING_LIGHT,
    ),
    COIL(
        DtcUrgency.SOON,
        listOf(Cause.WIRING, Cause.IGNITION_COIL, Cause.SPARK_PLUG),
        listOf(Check.PLUG_AND_WIRES, Check.CHECK_PLUGS, Check.SWAP_COIL),
        DtcCaution.FLASHING_LIGHT,
    ),
    OXYGEN_SENSOR(
        DtcUrgency.LATER,
        listOf(Cause.OXYGEN_SENSOR, Cause.WIRING, Cause.EXHAUST_LEAK),
        listOf(Check.PLUG_AND_WIRES, Check.FIND_EXHAUST_LEAK, Check.COMPARE_LIVE, Check.TEST_SENSOR),
    ),
    OXYGEN_HEATER(
        DtcUrgency.LATER,
        listOf(Cause.RELAY_OR_FUSE, Cause.WIRING, Cause.OXYGEN_SENSOR),
        listOf(Check.CHECK_FUSES, Check.PLUG_AND_WIRES, Check.TEST_SENSOR),
    ),
    CATALYST(
        DtcUrgency.LATER,
        listOf(Cause.EXHAUST_LEAK, Cause.OXYGEN_SENSOR, Cause.LONG_MISFIRE, Cause.CATALYST_WORN),
        listOf(Check.FIX_OTHERS_FIRST, Check.FIND_EXHAUST_LEAK, Check.COMPARE_LIVE, Check.TEST_CATALYST),
    ),
    ENGINE_POSITION(
        DtcUrgency.SOON,
        listOf(Cause.WIRING, Cause.SENSOR, Cause.TIMING_SLIPPED),
        listOf(Check.PLUG_AND_WIRES, Check.TEST_SENSOR, Check.CHECK_TIMING),
    ),
    VALVE_TIMING(
        DtcUrgency.SOON,
        listOf(Cause.OLD_OIL, Cause.OIL_VALVE, Cause.TIMING_SLIPPED),
        listOf(Check.CHECK_OIL, Check.PLUG_AND_WIRES, Check.CHECK_TIMING),
    ),
    OIL_PRESSURE(
        DtcUrgency.SOON,
        listOf(Cause.LOW_OIL, Cause.WIRING, Cause.SENSOR),
        listOf(Check.CHECK_OIL, Check.PLUG_AND_WIRES, Check.MEASURE_OIL_PRESSURE),
        DtcCaution.OIL_LIGHT,
    ),
    OVER_REV(DtcUrgency.SOON, listOf(Cause.OVER_REV), listOf(Check.CHECK_OIL, Check.MEASURE_COMPRESSION)),
    BOOST(
        DtcUrgency.SOON,
        listOf(Cause.BOOST_HOSE, Cause.WASTEGATE, Cause.SENSOR),
        listOf(Check.CHECK_HOSES, Check.PLUG_AND_WIRES, Check.COMPARE_LIVE),
    ),
    EGR(
        DtcUrgency.LATER,
        listOf(Cause.EGR_SOOT, Cause.WIRING),
        listOf(Check.PLUG_AND_WIRES, Check.CHECK_HOSES, Check.CLEAN_EGR),
    ),
    SECONDARY_AIR(
        DtcUrgency.LATER,
        listOf(Cause.RELAY_OR_FUSE, Cause.SECONDARY_AIR_PART, Cause.WIRING),
        listOf(Check.CHECK_FUSES, Check.CHECK_HOSES, Check.PLUG_AND_WIRES),
    ),
    FUEL_VAPOUR(
        DtcUrgency.LATER,
        listOf(Cause.FUEL_CAP, Cause.EVAP_HOSE, Cause.EVAP_VALVE),
        listOf(Check.CHECK_FUEL_CAP, Check.CHECK_HOSES, Check.CHECK_EVAP_VALVE),
    ),
    VAPOUR_VALVE(
        DtcUrgency.LATER,
        listOf(Cause.WIRING, Cause.EVAP_VALVE),
        listOf(Check.PLUG_AND_WIRES, Check.CHECK_EVAP_VALVE),
    ),
    FAN(
        DtcUrgency.SOON,
        listOf(Cause.RELAY_OR_FUSE, Cause.WIRING, Cause.COOLING_FAN),
        listOf(Check.CHECK_FUSES, Check.PLUG_AND_WIRES, Check.CHECK_FAN),
        DtcCaution.FAN_STARTS,
    ),
    CHARGING(
        DtcUrgency.SOON,
        listOf(Cause.WIRING, Cause.BATTERY, Cause.ALTERNATOR),
        listOf(Check.PLUG_AND_WIRES, Check.MEASURE_VOLTAGE),
    ),
    RELAY(
        DtcUrgency.SOON,
        listOf(Cause.RELAY_OR_FUSE, Cause.WIRING),
        listOf(Check.CHECK_FUSES, Check.PLUG_AND_WIRES),
    ),
    SENSOR_SUPPLY(
        DtcUrgency.SOON,
        listOf(Cause.SHORTED_SENSOR, Cause.WIRING, Cause.ECU),
        listOf(Check.PLUG_AND_WIRES, Check.UNPLUG_SENSORS, Check.ECU_WORKSHOP),
    ),
    WARNING_LIGHT(DtcUrgency.LATER, listOf(Cause.BULB, Cause.WIRING), listOf(Check.PLUG_AND_WIRES)),
    CONTROL_UNIT(
        DtcUrgency.SOON,
        listOf(Cause.BATTERY, Cause.WIRING, Cause.ECU),
        listOf(Check.MEASURE_VOLTAGE, Check.PLUG_AND_WIRES, Check.ECU_WORKSHOP),
    ),
    NETWORK(
        DtcUrgency.SOON,
        listOf(Cause.BATTERY, Cause.RELAY_OR_FUSE, Cause.WIRING, Cause.SILENT_UNIT),
        listOf(Check.MEASURE_VOLTAGE, Check.CHECK_FUSES, Check.PLUG_AND_WIRES, Check.ECU_WORKSHOP),
    ),
    AIRBAG(
        DtcUrgency.SOON,
        listOf(Cause.BATTERY, Cause.RELAY_OR_FUSE, Cause.SILENT_UNIT),
        listOf(Check.MEASURE_VOLTAGE, Check.ECU_WORKSHOP),
        DtcCaution.AIRBAG,
    ),
    GEARBOX(
        DtcUrgency.SOON,
        listOf(Cause.GEAR_OIL, Cause.WIRING, Cause.GEARBOX_VALVE, Cause.GEARBOX_WORN),
        listOf(Check.CHECK_GEAR_OIL, Check.PLUG_AND_WIRES, Check.GEARBOX_WORKSHOP),
    ),
    ;

    companion object {
        /** Null for manufacturer-specific codes and those only known by their area: how urgent they are is unknown. */
        fun of(code: DtcCode): DtcAdvice? = DtcMeanings.of(code)?.let(::of)

        private fun of(meaning: DtcMeaning): DtcAdvice =
            when (meaning.fault) {
                DtcFault.LOST -> if (meaning.part == DtcPart.AIRBAG_UNIT) AIRBAG else NETWORK
                DtcFault.LEAN -> if (meaning.part == DtcPart.OXYGEN_SENSOR) OXYGEN_SENSOR else LEAN
                DtcFault.RICH -> if (meaning.part == DtcPart.OXYGEN_SENSOR) OXYGEN_SENSOR else RICH
                else -> of(meaning.part, meaning.fault)
            }

        // One table; splitting it would only hide which part has no entry from the compiler's exhaustiveness check.
        @Suppress("LongMethod")
        private fun of(
            part: DtcPart,
            fault: DtcFault,
        ): DtcAdvice =
            when (part) {
                DtcPart.AIR_FLOW_SENSOR -> AIR_FLOW

                DtcPart.COOLANT_TEMP_SENSOR -> COOLANT_SENSOR

                DtcPart.COOLANT_TEMP -> if (fault == DtcFault.TOO_HIGH) OVERHEATING else RUNS_COLD

                DtcPart.THERMOSTAT -> RUNS_COLD

                DtcPart.THROTTLE_SENSOR, DtcPart.THROTTLE_MOTOR, DtcPart.PEDAL_SENSOR -> THROTTLE

                DtcPart.IDLE_SPEED -> IDLE

                DtcPart.FUEL_RAIL_SENSOR, DtcPart.FUEL_RAIL_PRESSURE, DtcPart.FUEL_PUMP -> FUEL_SUPPLY

                DtcPart.FUEL_MIXTURE, DtcPart.FUEL_MIXTURE_IDLE, DtcPart.FUEL_MIXTURE_REAR -> MIXTURE

                DtcPart.INJECTOR -> INJECTOR

                DtcPart.CYLINDER, DtcPart.CYLINDERS -> MISFIRE

                DtcPart.IGNITION_COIL -> COIL

                DtcPart.OXYGEN_SENSOR -> OXYGEN_SENSOR

                DtcPart.OXYGEN_SENSOR_HEATER -> OXYGEN_HEATER

                DtcPart.CATALYST -> CATALYST

                DtcPart.CRANKSHAFT_SENSOR, DtcPart.CAMSHAFT_SENSOR -> ENGINE_POSITION

                DtcPart.CAMSHAFT_TIMING, DtcPart.VALVE_TIMING_ACTUATOR -> VALVE_TIMING

                DtcPart.OIL_PRESSURE_SENSOR -> OIL_PRESSURE

                DtcPart.ENGINE_SPEED -> OVER_REV

                DtcPart.BOOST_PRESSURE -> BOOST

                DtcPart.EGR -> EGR

                DtcPart.SECONDARY_AIR -> SECONDARY_AIR

                DtcPart.EVAP_SYSTEM -> FUEL_VAPOUR

                DtcPart.PURGE_VALVE, DtcPart.VENT_VALVE -> VAPOUR_VALVE

                DtcPart.COOLING_FAN -> FAN

                DtcPart.SYSTEM_VOLTAGE, DtcPart.ALTERNATOR -> CHARGING

                DtcPart.STARTER_RELAY, DtcPart.MAIN_RELAY, DtcPart.AC_RELAY -> RELAY

                DtcPart.SENSOR_SUPPLY -> SENSOR_SUPPLY

                DtcPart.WARNING_LIGHT -> WARNING_LIGHT

                DtcPart.ECU -> CONTROL_UNIT

                DtcPart.DATA_BUS,
                DtcPart.ABS_UNIT,
                DtcPart.STEERING_UNIT,
                DtcPart.BODY_UNIT,
                DtcPart.INSTRUMENT_CLUSTER,
                -> NETWORK

                DtcPart.AIRBAG_UNIT -> AIRBAG

                DtcPart.TRANSMISSION,
                DtcPart.GEAR_SELECTOR_SENSOR,
                DtcPart.TRANSMISSION_TEMP_SENSOR,
                DtcPart.INPUT_SPEED_SENSOR,
                DtcPart.OUTPUT_SPEED_SENSOR,
                DtcPart.GEAR,
                DtcPart.CONVERTER_CLUTCH,
                DtcPart.PRESSURE_SOLENOID,
                DtcPart.SHIFT_SOLENOID,
                -> GEARBOX

                DtcPart.MANIFOLD_PRESSURE_SENSOR,
                DtcPart.SPEED_SENSOR,
                DtcPart.KNOCK_SENSOR,
                DtcPart.BOOST_SENSOR,
                DtcPart.STEERING_PRESSURE_SENSOR,
                -> SENSOR

                DtcPart.INTAKE_TEMP_SENSOR,
                DtcPart.FUEL_TEMP_SENSOR,
                DtcPart.OIL_TEMP_SENSOR,
                DtcPart.EGR_SENSOR,
                DtcPart.EVAP_PRESSURE_SENSOR,
                DtcPart.FUEL_LEVEL_SENSOR,
                DtcPart.EXHAUST_PRESSURE_SENSOR,
                DtcPart.AC_PRESSURE_SENSOR,
                -> MINOR_SENSOR
            }
    }
}
