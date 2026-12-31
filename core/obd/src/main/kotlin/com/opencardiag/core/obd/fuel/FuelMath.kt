package com.opencardiag.core.obd.fuel

/**
 * Petrol use worked out from the air the engine breathes: a petrol engine keeps the mass ratio of air to fuel close to
 * [STOICHIOMETRIC_RATIO], so air per second gives fuel per second. The sources are listed in
 * `features/04-fuel-consumption.md`.
 */
object FuelMath {
    /** Kilograms of air that burn one kilogram of petrol completely. */
    const val STOICHIOMETRIC_RATIO = 14.7

    /** Grams per litre. Pump petrol is 720–775 depending on grade, season and temperature. */
    const val PETROL_DENSITY = 745.0

    /** Grams of air per litre at 25 °C and 101.3 kPa, which is how SAE J1979 defines 100 % absolute load. */
    const val AIR_DENSITY = 1.184

    private const val SECONDS_PER_HOUR = 3600
    private const val PERCENT = 100

    /** A four-stroke cylinder fills once every two turns: turns per minute / 120 = fillings per second. */
    private const val FILLINGS = 120

    /** Of dry air, in kPa·L/(g·K). */
    private const val GAS_CONSTANT = 0.287
    private const val ZERO_CELSIUS = 273.15

    /**
     * Typical of a naturally aspirated engine at full throttle. The real figure differs per engine, which is why the
     * result can be corrected with a full-tank measurement.
     */
    private const val FULL_THROTTLE_EFFICIENCY = 0.85

    /**
     * Pressure, in kPa, of the burnt gas that stays in the cylinder and takes the place of fresh air. From an IKCO Dena
     * at idle: with 31 kPa in the manifold and 101 kPa outside its ECU reported 21.2 % load, not 31 / 101 = 30.7 %.
     */
    private const val RESIDUAL_PRESSURE = 12.0
    private const val SEA_LEVEL_PRESSURE = 101.0

    /** @param lambda actual air-fuel ratio relative to [STOICHIOMETRIC_RATIO]; below 1 is rich. */
    fun litresPerHour(
        airGramsPerSecond: Double,
        lambda: Double = 1.0,
    ): Double = airGramsPerSecond * SECONDS_PER_HOUR / (STOICHIOMETRIC_RATIO * lambda * PETROL_DENSITY)

    /** Grams of air per second from the absolute load (PID 43): air per filling, relative to the engine size. */
    fun airFromLoad(
        loadPercent: Double,
        rpm: Double,
        engineLitres: Double,
    ): Double = loadPercent / PERCENT * AIR_DENSITY * engineLitres * rpm / FILLINGS

    /** Grams of air per second from the manifold pressure, by the gas law ("speed-density"). */
    fun airFromPressure(
        manifoldKpa: Double,
        intakeCelsius: Double,
        rpm: Double,
        engineLitres: Double,
    ): Double {
        val gramsPerFilling = manifoldKpa * engineLitres / (GAS_CONSTANT * (intakeCelsius + ZERO_CELSIUS))
        return gramsPerFilling * volumetricEfficiency(manifoldKpa) * rpm / FILLINGS
    }

    /** How much of the cylinder really fills with fresh air: little at idle, most of it at full throttle. */
    fun volumetricEfficiency(manifoldKpa: Double): Double {
        if (manifoldKpa <= RESIDUAL_PRESSURE) return 0.0
        val fresh = 1 - RESIDUAL_PRESSURE / manifoldKpa
        return FULL_THROTTLE_EFFICIENCY * fresh / (1 - RESIDUAL_PRESSURE / SEA_LEVEL_PRESSURE)
    }
}
