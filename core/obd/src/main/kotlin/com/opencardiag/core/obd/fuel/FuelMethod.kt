package com.opencardiag.core.obd.fuel

import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.ObdResult
import com.opencardiag.core.obd.obd.FuelType
import com.opencardiag.core.obd.obd.PidDefinition
import com.opencardiag.core.obd.obd.Pids

/**
 * The ways to learn a car's fuel use, most accurate first.
 *
 * @param inputs read for every sample; a car must support all of them.
 * @param needsEngineSize the car reports how full the cylinders are, but not how big they are.
 */
enum class FuelMethod(
    val inputs: List<PidDefinition>,
    val needsEngineSize: Boolean,
) {
    /** The ECU reports litres per hour itself (PID 5E). */
    ECU_RATE(listOf(Pids.FUEL_RATE, Pids.VEHICLE_SPEED), needsEngineSize = false),

    /** Air measured by the mass air flow sensor (PID 10). */
    AIR_FLOW(listOf(Pids.MAF, Pids.ENGINE_RPM, Pids.ENGINE_LOAD, Pids.VEHICLE_SPEED), needsEngineSize = false),

    /** Air per filling as the ECU calculates it (PID 43). */
    ABSOLUTE_LOAD(listOf(Pids.ABSOLUTE_LOAD, Pids.ENGINE_RPM, Pids.VEHICLE_SPEED), needsEngineSize = true),

    /** Air estimated from manifold pressure, engine speed and air temperature. */
    MANIFOLD_PRESSURE(listOf(Pids.INTAKE_MAP, Pids.ENGINE_RPM, Pids.VEHICLE_SPEED), needsEngineSize = true),
    ;

    /**
     * Read less often, and used when the car has them. Fuel trims are what the ECU adds to or takes from the fuel it
     * calculated from its own air reading, so they only fit the methods that use that reading.
     */
    internal val corrections: List<PidDefinition>
        get() =
            when (this) {
                ECU_RATE -> emptyList()
                AIR_FLOW, ABSOLUTE_LOAD -> Pids.fuelTrims + Pids.LAMBDA_COMMANDED
                MANIFOLD_PRESSURE -> listOf(Pids.INTAKE_AIR_TEMP, Pids.LAMBDA_COMMANDED)
            }

    companion object {
        /** The best method for a car, or null when it reports too little for any. */
        fun best(supportedPids: Set<Int>): FuelMethod? =
            entries.firstOrNull { method ->
                val needed = if (method == MANIFOLD_PRESSURE) method.inputs + Pids.INTAKE_AIR_TEMP else method.inputs
                needed.all { it.pid in supportedPids }
            }
    }
}

/** Why the app can't tell the fuel use of a car. */
enum class FuelObstacle {
    /** The car reports too little. */
    NO_SENSORS,

    /** A diesel burns with a large and changing excess of air, so air says nothing about fuel. */
    DIESEL,

    /** Gas, alcohol or electricity: the calculation only knows petrol. */
    OTHER_FUEL,
}

sealed interface FuelSupport {
    data class Available(
        val method: FuelMethod,
    ) : FuelSupport

    data class Unavailable(
        val obstacle: FuelObstacle,
    ) : FuelSupport
}

private const val FUEL_TYPE_PID = 0x51

/**
 * Finds the best method for the connected car, and asks what it burns when that matters.
 *
 * A failed request is passed on instead of guessing petrol: that guess would show wrong numbers for a diesel.
 */
suspend fun ObdClient.fuelSupport(): ObdResult<FuelSupport> {
    val supported = link?.supportedPids.orEmpty()
    val method = FuelMethod.best(supported)
    val obstacle =
        when (method) {
            null -> {
                FuelObstacle.NO_SENSORS
            }

            // Litres are litres, whatever the fuel.
            FuelMethod.ECU_RATE -> {
                null
            }

            else -> {
                val fuel = if (FUEL_TYPE_PID in supported) readCode(FUEL_TYPE_PID) else ObdResult.NotSupported
                if (fuel is ObdResult.Failure) return fuel
                val status = readMonitorStatus()
                if (status is ObdResult.Failure) return status
                val isDiesel = (status as? ObdResult.Success)?.value?.compressionIgnition == true
                obstacle((fuel as? ObdResult.Success)?.value?.let(FuelType::burning), isDiesel)
            }
        }
    return ObdResult.Success(
        if (method != null && obstacle == null) {
            FuelSupport.Available(method)
        } else {
            FuelSupport.Unavailable(obstacle ?: FuelObstacle.NO_SENSORS)
        },
    )
}

private fun obstacle(
    fuel: FuelType?,
    isDiesel: Boolean,
): FuelObstacle? =
    when (fuel) {
        FuelType.DIESEL -> FuelObstacle.DIESEL
        FuelType.LPG, FuelType.CNG, FuelType.ALCOHOL, FuelType.ELECTRIC -> FuelObstacle.OTHER_FUEL
        else -> FuelObstacle.DIESEL.takeIf { isDiesel }
    }
