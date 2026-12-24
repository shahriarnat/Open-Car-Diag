package com.opencardiag.core.obd.fuel

/**
 * Fuel use now and since the last reset.
 *
 * @param kmPerLitre over the last seconds; null while standing still, where only [litresPerHour] means anything.
 * @param averageKmPerLitre null until the car has covered enough distance for a meaningful figure.
 */
data class FuelUse(
    val litresPerHour: Double,
    val kmPerLitre: Double?,
    val fuelCut: Boolean,
    val isMoving: Boolean,
    val distanceKm: Double,
    val litres: Double,
    val averageKmPerLitre: Double?,
) {
    /**
     * The correction that makes the average equal [realKmPerLitre], the consumption found out at the pump.
     *
     * Null when the trip is too short, or when the two are so far apart that something else must be wrong: the engine
     * size, or a mistyped number.
     *
     * @param current the correction [litres] already contains.
     */
    fun correctionFor(
        realKmPerLitre: Double,
        current: Double,
    ): Double? {
        if (distanceKm < FuelTrip.MIN_CORRECTION_KM || litres <= 0 || realKmPerLitre <= 0) return null
        val calculatedKmPerLitre = distanceKm / (litres / current)
        return (calculatedKmPerLitre / realKmPerLitre).takeIf { it in FuelTrip.PLAUSIBLE_CORRECTION }
    }
}

/**
 * Adds up distance and fuel over time.
 *
 * The average is total distance divided by total fuel, idling included. Averaging the momentary km/L values would be
 * wrong: a minute of coasting at 90 km/L would hide ten minutes of city traffic.
 */
class FuelTrip {
    private data class Interval(
        val endMillis: Long,
        val km: Double,
        val litres: Double,
    )

    private var last: Pair<Long, FuelSample>? = null
    private val recent = ArrayDeque<Interval>()
    private var km = 0.0
    private var litres = 0.0

    /** @param atMillis monotonic. After a longer pause nothing is added: the app doesn't know what the car did. */
    fun add(
        sample: FuelSample,
        atMillis: Long,
    ) {
        val (previousAt, previous) = last ?: (atMillis to sample)
        last = atMillis to sample
        val elapsed = atMillis - previousAt
        if (elapsed in 1..MAX_GAP_MS) {
            val hours = elapsed / MILLIS_PER_HOUR
            val interval =
                Interval(
                    endMillis = atMillis,
                    km = (previous.speedKmh + sample.speedKmh) / 2 * hours,
                    litres = (previous.litresPerHour + sample.litresPerHour) / 2 * hours,
                )
            km += interval.km
            litres += interval.litres
            recent += interval
        }
        while (recent.isNotEmpty() && atMillis - recent.first().endMillis >= WINDOW_MS) recent.removeFirst()
    }

    fun reset() {
        last = null
        recent.clear()
        km = 0.0
        litres = 0.0
    }

    /**
     * Null before the first sample.
     *
     * @param correction multiplies all fuel, also what was used before the correction was set.
     */
    fun use(correction: Double = 1.0): FuelUse? {
        val now = last?.second ?: return null
        val isMoving = now.speedKmh >= MOVING_KMH
        val recentKm = recent.sumOf { it.km }
        val recentLitres = recent.sumOf { it.litres } * correction
        return FuelUse(
            litresPerHour = now.litresPerHour * correction,
            kmPerLitre = if (isMoving && recentKm > 0) economy(recentKm, recentLitres) else null,
            fuelCut = now.fuelCut,
            isMoving = isMoving,
            distanceKm = km,
            litres = litres * correction,
            averageKmPerLitre = if (km >= MIN_AVERAGE_KM) economy(km, litres * correction) else null,
        )
    }

    private fun economy(
        km: Double,
        litres: Double,
    ): Double = if (litres > 0) minOf(km / litres, MAX_KM_PER_LITRE) else MAX_KM_PER_LITRE

    companion object {
        /** Shown while coasting, where km/L would otherwise be infinite; the usual limit of trip computers. */
        const val MAX_KM_PER_LITRE = 99.9

        /** A shorter trip is mostly warming up and says little about normal consumption. */
        const val MIN_CORRECTION_KM = 5.0
        internal val PLAUSIBLE_CORRECTION = 0.5..2.0

        private const val MILLIS_PER_HOUR = 3_600_000.0
        private const val MAX_GAP_MS = 5_000L
        private const val WINDOW_MS = 8_000L
        private const val MOVING_KMH = 3.0
        private const val MIN_AVERAGE_KM = 0.3
    }
}
