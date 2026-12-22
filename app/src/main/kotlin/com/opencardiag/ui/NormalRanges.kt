package com.opencardiag.ui

/** Where a live value sits relative to its normal range. */
enum class RangeStatus { NORMAL, LOW, HIGH }

/** The normal range of one value; a null bound means that side has no limit. */
data class NormalRange(
    val min: Double? = null,
    val max: Double? = null,
) {
    fun status(value: Double): RangeStatus =
        when {
            min != null && value < min -> RangeStatus.LOW
            max != null && value > max -> RangeStatus.HIGH
            else -> RangeStatus.NORMAL
        }
}

/**
 * Normal ranges of the live values for a petrol engine, from common workshop rules of thumb. They are deliberately
 * wide so a healthy car never shows red: a cold engine is not flagged as low, and values that depend on how the car
 * is driven (rpm, load, speed, throttle) have no range at all.
 */
object NormalRanges {
    private val ranges: Map<String, NormalRange> =
        mapOf(
            // Above 105 °C a petrol engine is overheating; a thermostat opens around 85–95 °C.
            "coolant_temp" to NormalRange(max = 105.0),
            "oil_temp" to NormalRange(max = 130.0),
            "intake_air_temp" to NormalRange(max = 70.0),
            // 12.2–12.8 V engine off, 13.5–14.7 V charging; outside 11.8–15 V the battery or alternator is suspect.
            "module_voltage" to NormalRange(min = 11.8, max = 15.0),
            // Fuel trims: short-term swings widely, a long-term trim beyond ±10 % points to a fault.
            "stft_b1" to NormalRange(min = -25.0, max = 25.0),
            "ltft_b1" to NormalRange(min = -10.0, max = 10.0),
            "stft_b2" to NormalRange(min = -25.0, max = 25.0),
            "ltft_b2" to NormalRange(min = -10.0, max = 10.0),
            "fuel_level" to NormalRange(min = 10.0),
        )

    /** NORMAL for a missing value or one without a known range. */
    fun status(
        key: String,
        value: Double?,
    ): RangeStatus = if (value == null) RangeStatus.NORMAL else ranges[key]?.status(value) ?: RangeStatus.NORMAL
}
