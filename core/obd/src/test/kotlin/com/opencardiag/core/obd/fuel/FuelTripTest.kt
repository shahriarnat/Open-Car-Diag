package com.opencardiag.core.obd.fuel

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FuelTripTest {
    private val trip = FuelTrip()
    private var now = 0L

    @Test
    fun `nothing to show before the first sample`() {
        assertThat(trip.use()).isNull()
    }

    @Test
    fun `a steady drive`() {
        drive(minutes = 30, kmh = 90.0, litresPerHour = 6.0)

        val use = trip.use()!!
        assertThat(use.kmPerLitre!!).isWithin(0.001).of(15.0)
        assertThat(use.averageKmPerLitre!!).isWithin(0.001).of(15.0)
        assertThat(use.distanceKm).isWithin(0.05).of(45.0)
        assertThat(use.litres).isWithin(0.01).of(3.0)
    }

    /** 30 km with 3 L, then 30 km with 1.5 L: 60 km / 4.5 L, not the mean of 10 and 20. */
    @Test
    fun `the average is total distance over total fuel`() {
        drive(minutes = 30, kmh = 60.0, litresPerHour = 6.0)
        drive(minutes = 30, kmh = 60.0, litresPerHour = 3.0)

        assertThat(trip.use()!!.averageKmPerLitre!!).isWithin(0.02).of(13.33)
    }

    @Test
    fun `idling uses fuel without covering distance`() {
        drive(minutes = 30, kmh = 60.0, litresPerHour = 4.0)
        drive(minutes = 30, kmh = 0.0, litresPerHour = 1.0)

        val use = trip.use()!!
        assertThat(use.isMoving).isFalse()
        assertThat(use.kmPerLitre).isNull()
        assertThat(use.litresPerHour).isEqualTo(1.0)
        assertThat(use.averageKmPerLitre!!).isWithin(0.02).of(12.0)
    }

    @Test
    fun `coasting without fuel shows the limit, not infinity`() {
        repeat(30) { add(kmh = 60.0, litresPerHour = 0.0, fuelCut = true) }

        val use = trip.use()!!
        assertThat(use.fuelCut).isTrue()
        assertThat(use.kmPerLitre).isEqualTo(FuelTrip.MAX_KM_PER_LITRE)
        assertThat(use.averageKmPerLitre).isEqualTo(FuelTrip.MAX_KM_PER_LITRE)
    }

    @Test
    fun `no average in the first few hundred metres`() {
        // 60 km/h is a kilometre a minute.
        repeat(17) { add(kmh = 60.0, litresPerHour = 6.0) }
        assertThat(trip.use()!!.averageKmPerLitre).isNull()

        repeat(3) { add(kmh = 60.0, litresPerHour = 6.0) }
        assertThat(trip.use()!!.averageKmPerLitre!!).isWithin(0.001).of(10.0)
    }

    /** The screen was off or the adapter busy: whatever the car did meanwhile is unknown, both distance and fuel. */
    @Test
    fun `a pause is left out`() {
        drive(minutes = 1, kmh = 60.0, litresPerHour = 6.0)
        val before = trip.use()!!

        now += 600_000
        trip.add(FuelSample(60.0, 6.0), now)

        val after = trip.use()!!
        assertThat(after.distanceKm).isEqualTo(before.distanceKm)
        assertThat(after.litres).isEqualTo(before.litres)
        // Nothing recent to divide yet.
        assertThat(after.kmPerLitre).isNull()
    }

    @Test
    fun `the current value forgets what happened more than eight seconds ago`() {
        drive(minutes = 1, kmh = 60.0, litresPerHour = 12.0)
        repeat(10) { add(kmh = 60.0, litresPerHour = 3.0) }

        assertThat(trip.use()!!.kmPerLitre!!).isWithin(0.001).of(20.0)
    }

    @Test
    fun `a sample that arrives twice counts once`() {
        add(kmh = 60.0, litresPerHour = 6.0)
        add(kmh = 60.0, litresPerHour = 6.0)
        val before = trip.use()

        trip.add(FuelSample(60.0, 6.0), now)

        assertThat(trip.use()).isEqualTo(before)
    }

    /** The app said 15 km/L, the pump says 12: the car really used 1.25 times as much. */
    @Test
    fun `a correction applies to the whole trip`() {
        drive(minutes = 30, kmh = 90.0, litresPerHour = 6.0)

        val use = trip.use(correction = 15.0 / 12.0)!!
        assertThat(use.averageKmPerLitre!!).isWithin(0.001).of(12.0)
        assertThat(use.kmPerLitre!!).isWithin(0.001).of(12.0)
        assertThat(use.litresPerHour).isWithin(0.001).of(7.5)
        assertThat(use.distanceKm).isEqualTo(trip.use()!!.distanceKm)
    }

    @Test
    fun `the correction follows from the real consumption, whatever is corrected already`() {
        drive(minutes = 30, kmh = 90.0, litresPerHour = 6.0)

        assertThat(trip.use()!!.correctionFor(realKmPerLitre = 12.0, current = 1.0)!!).isWithin(0.001).of(1.25)
        assertThat(trip.use(1.25)!!.correctionFor(realKmPerLitre = 12.0, current = 1.25)!!).isWithin(0.001).of(1.25)
        assertThat(trip.use(1.25)!!.correctionFor(realKmPerLitre = 15.0, current = 1.25)!!).isWithin(0.001).of(1.0)
    }

    @Test
    fun `no correction from a short trip or an implausible number`() {
        // 4 km, then 6 km.
        drive(minutes = 4, kmh = 60.0, litresPerHour = 4.0)
        assertThat(trip.use()!!.correctionFor(realKmPerLitre = 14.0, current = 1.0)).isNull()

        drive(minutes = 2, kmh = 60.0, litresPerHour = 4.0)
        val use = trip.use()!!
        assertThat(use.correctionFor(realKmPerLitre = 14.0, current = 1.0)).isNotNull()
        listOf(0.0, -1.0, 7.0, 40.0).forEach {
            assertThat(use.correctionFor(realKmPerLitre = it, current = 1.0)).isNull()
        }
    }

    @Test
    fun `reset starts over`() {
        drive(minutes = 30, kmh = 90.0, litresPerHour = 6.0)
        trip.reset()
        assertThat(trip.use()).isNull()

        add(kmh = 50.0, litresPerHour = 5.0)
        assertThat(trip.use()!!.distanceKm).isEqualTo(0.0)
    }

    private fun drive(
        minutes: Int,
        kmh: Double,
        litresPerHour: Double,
    ) = repeat(minutes * 60) { add(kmh, litresPerHour) }

    private fun add(
        kmh: Double,
        litresPerHour: Double,
        fuelCut: Boolean = false,
    ) {
        now += 1_000
        trip.add(FuelSample(kmh, litresPerHour, fuelCut), now)
    }
}
