package com.opencardiag.garage

import kotlinx.serialization.Serializable

/**
 * Everything the garage stores, as one document: it is saved as a single JSON file and is also the backup format.
 * Dates are epoch days (UTC, timezone free); distances are whole kilometres; costs are whole units of [currency].
 */
@Serializable
data class GarageData(
    val format: String = FORMAT,
    val schemaVersion: Int = SCHEMA_VERSION,
    val vehicles: List<Vehicle> = emptyList(),
    val plans: List<ServicePlan> = emptyList(),
    val records: List<ServiceRecord> = emptyList(),
    /** Label shown after every cost, such as "تومان" or "EUR"; null until the user picks one. */
    val currency: String? = null,
    /**
     * Plan id to the most urgent status already notified, so a service gets one "due soon" and one "overdue" reminder,
     * not one a day. Cleared when the service is recorded or its plan changes.
     */
    val notified: Map<String, DueStatus> = emptyMap(),
) {
    fun plansOf(vehicleId: String): List<ServicePlan> = plans.filter { it.vehicleId == vehicleId }

    fun recordsOf(vehicleId: String): List<ServiceRecord> = records.filter { it.vehicleId == vehicleId }

    companion object {
        const val FORMAT = "open-car-diag-garage"
        const val SCHEMA_VERSION = 1
    }
}

@Serializable
data class Vehicle(
    val id: String,
    val name: String,
    val model: String = "",
    val year: Int? = null,
    val plate: String = "",
    /** Used to predict km-based services until there are enough odometer readings to measure real use. */
    val monthlyKmEstimate: Int = DEFAULT_MONTHLY_KM,
    val readings: List<OdometerReading> = emptyList(),
) {
    companion object {
        const val DEFAULT_MONTHLY_KM = 1_500
    }
}

@Serializable
data class OdometerReading(
    val epochDay: Long,
    val km: Int,
)

/** A recurring service of one vehicle, due every [intervalKm] or [intervalMonths], whichever comes first. */
@Serializable
data class ServicePlan(
    val id: String,
    val vehicleId: String,
    val type: ServiceType,
    /** Only for [ServiceType.CUSTOM]. */
    val customName: String? = null,
    val intervalKm: Int? = null,
    val intervalMonths: Int? = null,
    val enabled: Boolean = true,
)

/** One service that was done. */
@Serializable
data class ServiceRecord(
    val id: String,
    val vehicleId: String,
    val type: ServiceType,
    /** The plan this record resets; null for one-off work. */
    val planId: String? = null,
    val customName: String? = null,
    val epochDay: Long,
    val odometerKm: Int? = null,
    /**
     * The odometer at which this service is due next, as the workshop wrote it on the sticker; null = [odometerKm]
     * plus the plan's interval. Reaching it makes the service overdue and sends a reminder.
     */
    val nextKm: Int? = null,
    val cost: Long? = null,
    val shop: String = "",
    val note: String = "",
)

/**
 * Common services with typical intervals for petrol cars in everyday use; users edit them per car. [critical] services
 * are the ones that damage the car or break the law when forgotten, and get stronger reminders.
 */
@Serializable
enum class ServiceType(
    val defaultKm: Int?,
    val defaultMonths: Int?,
    val critical: Boolean,
) {
    ENGINE_OIL(5_000, 6, critical = true),
    OIL_FILTER(5_000, 6, critical = false),
    AIR_FILTER(15_000, 12, critical = false),
    CABIN_FILTER(15_000, 12, critical = false),
    FUEL_FILTER(30_000, 24, critical = false),
    BRAKE_PADS(30_000, null, critical = true),
    BRAKE_FLUID(null, 24, critical = true),
    COOLANT(40_000, 24, critical = false),
    SPARK_PLUGS(30_000, null, critical = false),
    TIMING_BELT(60_000, 48, critical = true),
    TIRES(50_000, 60, critical = true),
    BATTERY(null, 36, critical = false),
    TRANSMISSION_OIL(60_000, 48, critical = false),
    WIPERS(null, 12, critical = false),
    INSPECTION(null, 12, critical = true),
    INSURANCE(null, 12, critical = true),
    CUSTOM(null, null, critical = false),
    ;

    companion object {
        /** What a new car starts with: every standard service. */
        val standard: List<ServiceType> = entries.filter { it != CUSTOM }
    }
}
