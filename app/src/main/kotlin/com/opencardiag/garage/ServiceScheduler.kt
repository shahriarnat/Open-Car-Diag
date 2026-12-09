package com.opencardiag.garage

import kotlinx.serialization.Serializable
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Ordered by urgency. */
@Serializable
enum class DueStatus { OK, SOON, OVERDUE }

/** How fast a car is driven; [measured] is false while it is still the owner's monthly estimate. */
data class UsageRate(
    val kmPerDay: Double,
    val measured: Boolean,
)

/**
 * When [plan] is next due. [dueDay] is the earlier of the date limit and the day the km limit is expected to be
 * reached at the current usage. [fromHistory] is false when no service was recorded yet, so the count starts from the
 * first odometer reading: the UI then asks for the last service to make it accurate.
 */
data class ServiceDue(
    val plan: ServicePlan,
    val lastDone: ServiceRecord?,
    val fromHistory: Boolean,
    val dueKm: Int?,
    val dueDay: Long?,
    val kmLeft: Int?,
    val daysLeft: Long?,
    val status: DueStatus,
)

object ServiceScheduler {
    /** Usage is measured only over at least this many days, so two readings a day apart don't mislead. */
    const val MIN_MEASURE_DAYS = 14
    const val SOON_DAYS = 14
    private const val SOON_KM_SHARE = 0.1
    private const val SOON_KM_MIN = 300
    private const val SOON_KM_MAX = 1_000
    private const val DAYS_PER_MONTH = 30.4

    /** Keeps 4 500 km at 49.999… km/day at 90 days, not 91. */
    private const val EPSILON = 1e-6

    /** Odometer readings from the car itself and from service records, oldest first. */
    fun readings(
        vehicle: Vehicle,
        records: List<ServiceRecord>,
    ): List<OdometerReading> =
        (
            vehicle.readings +
                records
                    .filter { it.vehicleId == vehicle.id }
                    .mapNotNull { r -> r.odometerKm?.let { OdometerReading(r.epochDay, it) } }
        ).sortedWith(compareBy({ it.epochDay }, { it.km }))

    fun usage(
        vehicle: Vehicle,
        readings: List<OdometerReading>,
    ): UsageRate {
        val first = readings.firstOrNull()
        val last = readings.lastOrNull()
        if (first != null && last != null) {
            val days = last.epochDay - first.epochDay
            if (days >= MIN_MEASURE_DAYS && last.km > first.km) {
                return UsageRate((last.km - first.km).toDouble() / days, measured = true)
            }
        }
        return UsageRate(vehicle.monthlyKmEstimate.coerceAtLeast(0) / DAYS_PER_MONTH, measured = false)
    }

    /** The odometer today, extrapolated from the latest reading; null with no reading at all. */
    fun estimatedKm(
        readings: List<OdometerReading>,
        rate: UsageRate,
        today: Long,
    ): Int? {
        val last = readings.lastOrNull() ?: return null
        val days = (today - last.epochDay).coerceAtLeast(0)
        return last.km + (rate.kmPerDay * days).roundToInt()
    }

    /**
     * Why a new reading can't be right, or null if it fits: odometers only go up, so it must not be lower than an
     * earlier reading nor higher than a later one. A higher reading on the same day is fine: the car was driven since,
     * for example after a service was recorded that morning.
     */
    fun checkReading(
        readings: List<OdometerReading>,
        epochDay: Long,
        km: Int,
    ): ReadingProblem? =
        when {
            km < 0 -> ReadingProblem.NEGATIVE
            readings.any { it.epochDay <= epochDay && it.km > km } -> ReadingProblem.LOWER_THAN_BEFORE
            readings.any { it.epochDay > epochDay && it.km < km } -> ReadingProblem.HIGHER_THAN_AFTER
            else -> null
        }

    fun due(
        data: GarageData,
        vehicle: Vehicle,
        today: Long,
    ): List<ServiceDue> {
        val records = data.recordsOf(vehicle.id)
        val readings = readings(vehicle, records)
        val rate = usage(vehicle, readings)
        // A service never recorded counts from when the car was added, not from an older record of another service.
        val tracked = vehicle.readings.minOfOrNull { it.epochDay } ?: readings.firstOrNull()?.epochDay
        val car = CarState(readings, rate, estimatedKm(readings, rate, today), today, tracked)
        return data
            .plansOf(vehicle.id)
            .filter { it.enabled }
            .map { plan -> car.due(plan, records.filter { it.planId == plan.id }) }
            // A plan without intervals is still tracked when its last record names the next km.
            .filter { it.plan.intervalKm != null || it.plan.intervalMonths != null || it.dueKm != null }
            .sortedWith(compareByDescending<ServiceDue> { it.status }.thenBy { it.daysLeft ?: Long.MAX_VALUE })
    }

    /** One car's odometer history and usage, as of [today]. */
    private class CarState(
        val readings: List<OdometerReading>,
        val rate: UsageRate,
        val nowKm: Int?,
        val today: Long,
        val trackedSince: Long?,
    ) {
        fun due(
            plan: ServicePlan,
            history: List<ServiceRecord>,
        ): ServiceDue {
            val last = history.maxWithOrNull(compareBy({ it.epochDay }, { it.odometerKm }))
            val baseDay = last?.epochDay ?: trackedSince
            // A record without km: the odometer that day is estimated from the readings before it.
            val baseKm = last?.odometerKm ?: baseDay?.let(::kmOn)

            val dueKm = last?.nextKm ?: plan.intervalKm?.let { interval -> baseKm?.plus(interval) }
            val kmLeft = dueKm?.let { due -> nowKm?.let { due - it } }
            val byDateDay =
                plan.intervalMonths?.let { months ->
                    baseDay?.let { LocalDate.ofEpochDay(it).plusMonths(months.toLong()).toEpochDay() }
                }
            val dueDay = listOfNotNull(kmLeft?.let(::dayForKm), byDateDay).minOrNull()
            val daysLeft = dueDay?.let { it - today }
            val overdue = (kmLeft != null && kmLeft <= 0) || (byDateDay != null && byDateDay <= today)
            val status =
                when {
                    overdue -> DueStatus.OVERDUE
                    isSoon(soonKm(plan, dueKm, baseKm), kmLeft, daysLeft) -> DueStatus.SOON
                    else -> DueStatus.OK
                }
            return ServiceDue(plan, last, last != null, dueKm, dueDay, kmLeft, daysLeft, status)
        }

        /** The day [kmLeft] more km will have been driven; null when the car isn't driven at all. */
        private fun dayForKm(kmLeft: Int): Long? =
            when {
                kmLeft <= 0 -> today
                rate.kmPerDay > 0 -> today + ceil(kmLeft / rate.kmPerDay - EPSILON).toLong()
                else -> null
            }

        /** How close to [dueKm] counts as soon: a share of the distance between two services. */
        private fun soonKm(
            plan: ServicePlan,
            dueKm: Int?,
            baseKm: Int?,
        ): Int? {
            val span = plan.intervalKm ?: dueKm?.let { due -> baseKm?.let { due - it } }
            return span?.let { (it * SOON_KM_SHARE).roundToInt().coerceIn(SOON_KM_MIN, SOON_KM_MAX) }
        }

        private fun isSoon(
            soonKm: Int?,
            kmLeft: Int?,
            daysLeft: Long?,
        ): Boolean {
            val byDays = daysLeft != null && daysLeft <= SOON_DAYS
            val byKm = kmLeft != null && soonKm != null && kmLeft <= soonKm
            return byDays || byKm
        }

        /** The odometer on [day]: the reading of that day, or extrapolated from the latest reading before it. */
        private fun kmOn(day: Long): Int? {
            val before = readings.lastOrNull { it.epochDay <= day } ?: return readings.firstOrNull()?.km
            return before.km + (rate.kmPerDay * (day - before.epochDay)).roundToInt()
        }
    }
}

enum class ReadingProblem { NEGATIVE, LOWER_THAN_BEFORE, HIGHER_THAN_AFTER }
