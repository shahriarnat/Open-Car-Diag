package com.opencardiag.core.obd.fuel

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.opencardiag.core.obd.ObdResult
import kotlinx.coroutines.test.runTest
import org.junit.Test

class FuelMethodTest {
    @Test
    fun `the most accurate method the car supports wins`() {
        val everything = setOf(0x03, 0x04, 0x0B, 0x0C, 0x0D, 0x0F, 0x10, 0x43, 0x5E)

        assertThat(FuelMethod.best(everything)).isEqualTo(FuelMethod.ECU_RATE)
        assertThat(FuelMethod.best(everything - 0x5E)).isEqualTo(FuelMethod.AIR_FLOW)
        assertThat(FuelMethod.best(everything - 0x5E - 0x10)).isEqualTo(FuelMethod.ABSOLUTE_LOAD)
        assertThat(FuelMethod.best(everything - 0x5E - 0x10 - 0x43)).isEqualTo(FuelMethod.MANIFOLD_PRESSURE)
    }

    @Test
    fun `no method without speed, or without the temperature of the air`() {
        assertThat(FuelMethod.best(setOf(0x04, 0x0B, 0x0C, 0x0F, 0x10, 0x43, 0x5E))).isNull()
        assertThat(FuelMethod.best(setOf(0x04, 0x0B, 0x0C, 0x0D))).isNull()
        assertThat(FuelMethod.best(emptySet())).isNull()
    }

    /** PIDs reported by the IKCO Dena (Bosch ME7.4.9). */
    @Test
    fun `the Dena is measured by manifold pressure`() {
        val dena = setOf(0x01, 0x03, 0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x11, 0x13, 0x15, 0x34)

        assertThat(FuelMethod.best(dena)).isEqualTo(FuelMethod.MANIFOLD_PRESSURE)
    }

    @Test
    fun `a petrol car is supported`() =
        runTest {
            val answers = arrayOf(0x01 to PETROL_ENGINE, 0x0B to "32", 0x0C to "20 00", 0x0D to "3C", 0x0F to "41")

            assertThat(TestCar(*answers).support())
                .isEqualTo(FuelSupport.Available(FuelMethod.MANIFOLD_PRESSURE))
            assertThat(TestCar(*answers, 0x51 to "01").support())
                .isEqualTo(FuelSupport.Available(FuelMethod.MANIFOLD_PRESSURE))
        }

    @Test
    fun `air says nothing about the fuel of a diesel`() =
        runTest {
            val airFlow = arrayOf(0x04 to "40", 0x0C to "20 00", 0x0D to "3C", 0x10 to "03 E8")

            assertThat(TestCar(*airFlow, 0x01 to PETROL_ENGINE, 0x51 to "04").support())
                .isEqualTo(FuelSupport.Unavailable(FuelObstacle.DIESEL))
            // Without a fuel type, the kind of self-tests gives it away.
            assertThat(TestCar(*airFlow, 0x01 to DIESEL_ENGINE).support())
                .isEqualTo(FuelSupport.Unavailable(FuelObstacle.DIESEL))
            // Unless the ECU does the calculation.
            assertThat(TestCar(*airFlow, 0x01 to DIESEL_ENGINE, 0x51 to "04", 0x5E to "00 64").support())
                .isEqualTo(FuelSupport.Available(FuelMethod.ECU_RATE))
        }

    @Test
    fun `a bi-fuel car is judged by the fuel it runs on now`() =
        runTest {
            val airFlow = arrayOf(0x01 to PETROL_ENGINE, 0x04 to "40", 0x0C to "20 00", 0x0D to "3C", 0x10 to "03 E8")
            // Mode 01 PID 51. Bi-fuel now on: 09 petrol, 0A methanol, 0B ethanol, 0C LPG, 0D CNG, 0E propane,
            // 17 diesel. Hybrids: 11 petrol, 12 ethanol, 13 diesel.
            val expected =
                mapOf(
                    "09" to FuelSupport.Available(FuelMethod.AIR_FLOW),
                    "11" to FuelSupport.Available(FuelMethod.AIR_FLOW),
                    "0A" to FuelSupport.Unavailable(FuelObstacle.OTHER_FUEL),
                    "0B" to FuelSupport.Unavailable(FuelObstacle.OTHER_FUEL),
                    "0C" to FuelSupport.Unavailable(FuelObstacle.OTHER_FUEL),
                    "0D" to FuelSupport.Unavailable(FuelObstacle.OTHER_FUEL),
                    "0E" to FuelSupport.Unavailable(FuelObstacle.OTHER_FUEL),
                    "12" to FuelSupport.Unavailable(FuelObstacle.OTHER_FUEL),
                    "13" to FuelSupport.Unavailable(FuelObstacle.DIESEL),
                    "17" to FuelSupport.Unavailable(FuelObstacle.DIESEL),
                )
            for ((fuelType, support) in expected) {
                assertWithMessage("fuel type $fuelType")
                    .that(TestCar(*airFlow, 0x51 to fuelType).support())
                    .isEqualTo(support)
            }
        }

    @Test
    fun `gas and electric cars are not calculated as petrol`() =
        runTest {
            val airFlow = arrayOf(0x01 to PETROL_ENGINE, 0x04 to "40", 0x0C to "20 00", 0x0D to "3C", 0x10 to "03 E8")

            for (fuelType in listOf("02", "05", "06", "08")) {
                assertThat(TestCar(*airFlow, 0x51 to fuelType).support())
                    .isEqualTo(FuelSupport.Unavailable(FuelObstacle.OTHER_FUEL))
            }
        }

    @Test
    fun `a car without the needed sensors is not asked anything`() =
        runTest {
            val car = TestCar(0x01 to PETROL_ENGINE, 0x0C to "20 00")
            val client = car.connect()

            assertThat(client.fuelSupport())
                .isEqualTo(ObdResult.Success(FuelSupport.Unavailable(FuelObstacle.NO_SENSORS)))
            assertThat(car.asked).isEmpty()
        }

    /** Guessing petrol would show wrong numbers for a diesel. */
    @Test
    fun `a lost answer is a failure, not a petrol car`() =
        runTest {
            val car = TestCar(0x01 to null, 0x04 to "40", 0x0C to "20 00", 0x0D to "3C", 0x10 to "03 E8")

            assertThat(car.connect().fuelSupport()).isInstanceOf(ObdResult.Failure::class.java)
        }

    private suspend fun TestCar.support(): FuelSupport? = (connect().fuelSupport() as? ObdResult.Success)?.value

    private companion object {
        const val PETROL_ENGINE = "00 07 65 04"
        const val DIESEL_ENGINE = "00 0F 6B 00"
    }
}
