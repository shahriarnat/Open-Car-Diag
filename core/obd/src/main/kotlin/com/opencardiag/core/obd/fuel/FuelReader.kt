package com.opencardiag.core.obd.fuel

import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.ObdResult
import com.opencardiag.core.obd.obd.FuelControl
import com.opencardiag.core.obd.obd.PidDefinition
import com.opencardiag.core.obd.obd.Pids

/** Speed and fuel use at one moment. @param fuelCut the car rolls and the ECU injects nothing. */
data class FuelSample(
    val speedKmh: Double,
    val litresPerHour: Double,
    val fuelCut: Boolean = false,
)

/**
 * Reads what [method] needs and turns it into fuel use.
 *
 * On K-Line every request takes about a quarter of a second, so values that change slowly are read only every
 * [CORRECTIONS_INTERVAL_MS] there.
 *
 * @param engineLitres required by methods with [FuelMethod.needsEngineSize].
 * @param clock monotonic milliseconds.
 */
class FuelReader(
    private val obd: ObdClient,
    private val method: FuelMethod,
    private val engineLitres: Double?,
    private val clock: () -> Long,
) {
    private val supported = obd.link?.supportedPids.orEmpty()
    private val corrections = method.corrections.filter { it.pid in supported }
    private val values = mutableMapOf<String, Double>()
    private var correctionsReadAt: Long? = null

    init {
        require(engineLitres != null || !method.needsEngineSize) { "$method needs the engine size" }
    }

    /** [ObdResult.NotSupported] when the car skipped an answer: there is no sample then, but the link is fine. */
    suspend fun read(): ObdResult<FuelSample> {
        for (definition in method.inputs) {
            when (val answer = obd.readPid(definition)) {
                is ObdResult.Success -> values[definition.key] = answer.value.value
                ObdResult.NotSupported -> return ObdResult.NotSupported
                is ObdResult.Failure -> return answer
            }
        }
        refreshCorrections()
        val litresPerHour = litresPerHour() ?: return ObdResult.NotSupported
        val fuelCut = isFuelCut()
        val speed = values.getValue(Pids.VEHICLE_SPEED.key)
        return ObdResult.Success(FuelSample(speed, if (fuelCut) 0.0 else litresPerHour, fuelCut))
    }

    private suspend fun refreshCorrections() {
        val readAt = correctionsReadAt
        val isFresh = readAt != null && clock() - readAt < CORRECTIONS_INTERVAL_MS
        if (isFresh && obd.link?.protocol?.isCan != true) return
        for (definition in corrections) {
            val answer = obd.readPid(definition)
            if (answer is ObdResult.Success) values[definition.key] = answer.value.value
        }
        correctionsReadAt = clock()
    }

    private fun litresPerHour(): Double? {
        val litres = engineLitres ?: 0.0
        val rpm = values[Pids.ENGINE_RPM.key] ?: 0.0
        // Commanded, not measured: with the oxygen sensor's own value every measuring error would count as fuel.
        val lambda = values[Pids.LAMBDA_COMMANDED.key]?.takeIf { it > 0 } ?: 1.0
        return when (method) {
            FuelMethod.ECU_RATE -> {
                value(Pids.FUEL_RATE)
            }

            FuelMethod.AIR_FLOW -> {
                // Some sensors report a little air even when the engine stands still.
                if (rpm > 0) FuelMath.litresPerHour(value(Pids.MAF), lambda) * trim() else 0.0
            }

            FuelMethod.ABSOLUTE_LOAD -> {
                val air = FuelMath.airFromLoad(value(Pids.ABSOLUTE_LOAD), rpm, litres)
                FuelMath.litresPerHour(air, lambda) * trim()
            }

            FuelMethod.MANIFOLD_PRESSURE -> {
                // Without it there is no result at all, so ask again next time instead of in ten seconds.
                val intake = values[Pids.INTAKE_AIR_TEMP.key] ?: return null.also { correctionsReadAt = null }
                FuelMath.litresPerHour(
                    FuelMath.airFromPressure(value(Pids.INTAKE_MAP), intake, rpm, litres),
                    lambda,
                )
            }
        }
    }

    private fun value(input: PidDefinition): Double = values.getValue(input.key)

    /** Short-term and long-term trims multiply; cars with two banks get the average of both. */
    private fun trim(): Double =
        Pids.fuelTrims
            .mapNotNull { trim -> values[trim.key]?.let { trim.key.substringBefore('_') to 1 + it / PERCENT } }
            .groupBy({ it.first }, { it.second })
            .values
            .fold(1.0) { product, banks -> product * banks.average() }

    /**
     * Coasting in gear with a closed throttle: air still flows, but the ECU injects no fuel, so the calculated value
     * would be too high. Status "open loop because of driving conditions" also means full power, so it only counts
     * while the engine is nearly empty of air. That condition also saves a request on every other sample.
     */
    private suspend fun isFuelCut(): Boolean {
        val (load, limit) =
            when (method) {
                FuelMethod.ECU_RATE -> return value(Pids.FUEL_RATE) <= 0 && value(Pids.VEHICLE_SPEED) > COASTING_KMH
                FuelMethod.AIR_FLOW -> Pids.ENGINE_LOAD to CLOSED_THROTTLE_LOAD
                FuelMethod.ABSOLUTE_LOAD -> Pids.ABSOLUTE_LOAD to CLOSED_THROTTLE_LOAD
                FuelMethod.MANIFOLD_PRESSURE -> Pids.INTAKE_MAP to CLOSED_THROTTLE_KPA
            }
        val isCoasting =
            value(load) < limit && value(Pids.ENGINE_RPM) > IDLE_RPM && value(Pids.VEHICLE_SPEED) > COASTING_KMH
        if (!isCoasting || FUEL_SYSTEM_PID !in supported) return false
        val status = obd.readCode(FUEL_SYSTEM_PID) as? ObdResult.Success
        return status?.value?.let(FuelControl::of) == FuelControl.OPEN_DRIVING
    }

    private companion object {
        const val PERCENT = 100
        const val CORRECTIONS_INTERVAL_MS = 10_000L
        const val FUEL_SYSTEM_PID = 0x03

        /** Idle is about 30 kPa and 20 % load; above these limits the driver is on the throttle. */
        const val CLOSED_THROTTLE_KPA = 35.0
        const val CLOSED_THROTTLE_LOAD = 25.0
        const val IDLE_RPM = 1200.0
        const val COASTING_KMH = 10.0
    }
}
