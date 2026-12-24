package com.opencardiag.core.obd.fuel

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.ObdResult
import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.vehicle.IranianEcuCatalog
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test

class FuelReaderTest {
    private var now = 0L

    @Test
    fun `the ECU's own figure is used as it is`() =
        runTest {
            // 100 / 20 = 5 L/h at 100 km/h.
            val car = TestCar(0x0D to "64", 0x5E to "00 64")

            assertThat(car.reader().sample()).isEqualTo(FuelSample(speedKmh = 100.0, litresPerHour = 5.0))
            assertThat(car.asked).containsExactly("015E", "010D").inOrder()
        }

    /** 10 g/s at 60 km/h: 3.29 L/h, 18.3 km/L. */
    @Test
    fun `fuel from the air flow sensor`() =
        runTest {
            val car = TestCar(0x04 to "80", 0x0C to "20 00", 0x0D to "3C", 0x10 to "03 E8")
            val sample = car.reader().sample()

            assertThat(sample.litresPerHour).isWithin(0.01).of(3.29)
            assertThat(sample.speedKmh / sample.litresPerHour).isWithin(0.1).of(18.3)
        }

    /** +25 % short-term and -10 % long-term on bank 1, nothing on bank 2: 1.125 × 0.95. */
    @Test
    fun `fuel trims multiply, averaged over the banks`() =
        runTest {
            val airFlow = arrayOf(0x04 to "80", 0x0C to "20 00", 0x0D to "3C", 0x10 to "03 E8")
            val plain = TestCar(*airFlow).reader().sample().litresPerHour
            val oneBank = TestCar(*airFlow, 0x06 to "A0", 0x07 to "73").reader().sample().litresPerHour
            val twoBanks =
                TestCar(*airFlow, 0x06 to "A0", 0x07 to "73", 0x08 to "80", 0x09 to "80")
                    .reader()
                    .sample()
                    .litresPerHour

            assertThat(oneBank / plain).isWithin(0.005).of(1.25 * 0.9)
            assertThat(twoBanks / plain).isWithin(0.005).of(1.125 * 0.95)
        }

    @Test
    fun `a commanded rich mixture counts, an empty value doesn't`() =
        runTest {
            val airFlow = arrayOf(0x04 to "FF", 0x0C to "20 00", 0x0D to "3C", 0x10 to "03 E8")
            val plain = TestCar(*airFlow).reader().sample().litresPerHour
            // 0x7000 / 32768 = 0.875
            val rich = TestCar(*airFlow, 0x44 to "70 00").reader().sample().litresPerHour
            val empty = TestCar(*airFlow, 0x44 to "00 00").reader().sample().litresPerHour

            assertThat(rich).isWithin(0.001).of(plain / 0.875)
            assertThat(empty).isEqualTo(plain)
        }

    @Test
    fun `fuel from absolute load and engine size`() =
        runTest {
            // 0x0033 × 100 / 255 = 20 %, 2048 rpm.
            val car = TestCar(0x0C to "20 00", 0x0D to "3C", 0x43 to "00 33")

            val expected = FuelMath.litresPerHour(FuelMath.airFromLoad(20.0, 2048.0, 1.6))
            assertThat(car.reader(engineLitres = 1.6).sample().litresPerHour).isWithin(0.001).of(expected)
        }

    /** The trims correct the ECU's own air reading, which this method doesn't use. */
    @Test
    fun `fuel from manifold pressure ignores the trims`() =
        runTest {
            val car = TestCar(*CRUISING, 0x06 to "A0", 0x07 to "A0")

            val expected = FuelMath.litresPerHour(FuelMath.airFromPressure(50.0, 25.0, 2700.0, 1.648))
            assertThat(car.reader(engineLitres = 1.648).sample().litresPerHour).isWithin(0.001).of(expected)
            assertThat(car.asked).containsNoneOf("0106", "0107")
        }

    @Test
    fun `an engine size is required when the car doesn't report amounts`() =
        runTest {
            val client = TestCar(*CRUISING).connect()

            assertThrows(IllegalArgumentException::class.java) {
                FuelReader(client, FuelMethod.MANIFOLD_PRESSURE, engineLitres = null) { now }
            }
        }

    /** On K-Line a request takes a quarter of a second. */
    @Test
    fun `slowly changing values are read every ten seconds on K-Line and always on CAN`() =
        runTest {
            val slow = TestCar(*CRUISING)
            val slowReader = slow.reader(engineLitres = 1.6)
            slowReader.sample()
            now += 9_000
            slowReader.sample()
            assertThat(slow.asked.count { it == "010F" }).isEqualTo(1)
            now += 1_000
            slowReader.sample()
            assertThat(slow.asked.count { it == "010F" }).isEqualTo(2)

            val fast = TestCar(*CRUISING, protocol = ElmProtocol.ISO_15765_4_CAN_11BIT_500K)
            val fastReader = fast.reader(engineLitres = 1.6)
            repeat(3) { fastReader.sample() }
            assertThat(fast.asked.count { it == "010F" }).isEqualTo(3)
        }

    @Test
    fun `no fuel is used while the car pushes the engine`() =
        runTest {
            val car = TestCar(*COASTING, 0x03 to "04 00")

            assertThat(car.reader(engineLitres = 1.6).sample())
                .isEqualTo(FuelSample(speedKmh = 80.0, litresPerHour = 0.0, fuelCut = true))
        }

    /** The same status is reported at full power, where the engine uses the most fuel of all. */
    @Test
    fun `open loop at high load is not a fuel cut`() =
        runTest {
            val car = TestCar(*CRUISING, 0x03 to "04 00")
            car.data[0x0B] = "5F"

            val sample = car.reader(engineLitres = 1.6).sample()
            assertThat(sample.fuelCut).isFalse()
            assertThat(sample.litresPerHour).isGreaterThan(8.0)
            assertThat(car.asked).doesNotContain("0103")
        }

    @Test
    fun `low load alone is not a fuel cut`() =
        runTest {
            // Closed loop: the ECU still injects.
            assertThat(TestCar(*COASTING, 0x03 to "02 00").reader(1.6).sample().fuelCut).isFalse()
            // Engine idling in neutral, whatever the status says.
            val rolling = TestCar(*COASTING, 0x03 to "04 00").also { it.data[0x0C] = "0D 20" }
            assertThat(rolling.reader(1.6).sample().fuelCut).isFalse()
            // The driver revs the engine of a standing car.
            val standing = TestCar(*COASTING, 0x03 to "04 00").also { it.data[0x0D] = "00" }
            assertThat(standing.reader(1.6).sample().fuelCut).isFalse()
        }

    @Test
    fun `a stopped engine uses nothing, whatever the air sensor says`() =
        runTest {
            val car = TestCar(0x04 to "00", 0x0C to "00 00", 0x0D to "00", 0x10 to "00 20")

            assertThat(car.reader().sample().litresPerHour).isEqualTo(0.0)
        }

    @Test
    fun `a skipped answer gives no sample, a silent car a failure`() =
        runTest {
            val car = TestCar(*CRUISING)
            val reader = car.reader(engineLitres = 1.6)

            car.data -= 0x0C
            assertThat(reader.read()).isEqualTo(ObdResult.NotSupported)
            car.data[0x0C] = null
            assertThat(reader.read()).isInstanceOf(ObdResult.Failure::class.java)
        }

    @Test
    fun `a missed air temperature is asked again at once`() =
        runTest {
            val car = TestCar(*CRUISING)
            val reader = car.reader(engineLitres = 1.6)

            val temperature = car.data.remove(0x0F)
            assertThat(reader.read()).isEqualTo(ObdResult.NotSupported)
            car.data[0x0F] = temperature
            assertThat(reader.read()).isInstanceOf(ObdResult.Success::class.java)
        }

    /** The whole demo drive must look like a real car: this is what people see first. */
    @Test
    fun `the demo car drives a believable trip`() =
        runTest {
            val client = ObdClient(ElmSession(DemoVehicle(driving = true).transport()))
            client.connect(IranianEcuCatalog.fallbackOrder)
            assertThat(client.fuelSupport())
                .isEqualTo(ObdResult.Success(FuelSupport.Available(FuelMethod.MANIFOLD_PRESSURE)))

            val reader = FuelReader(client, FuelMethod.MANIFOLD_PRESSURE, engineLitres = 1.6) { now }
            val trip = FuelTrip()
            val seen =
                List(410) {
                    now += 250
                    trip.add((reader.read() as ObdResult.Success).value, now)
                    checkNotNull(trip.use())
                }

            assertThat(seen.any { it.fuelCut }).isTrue()
            assertThat(seen.filter { !it.isMoving }.map { it.litresPerHour }.max()).isLessThan(1.2)
            assertThat(seen.last().distanceKm).isWithin(0.4).of(1.4)
            assertThat(seen.last().averageKmPerLitre!!).isWithin(3.0).of(13.0)
        }

    private suspend fun TestCar.reader(engineLitres: Double? = null): FuelReader {
        val client = connect()
        val method = checkNotNull(FuelMethod.best(client.link!!.supportedPids))
        return FuelReader(client, method, engineLitres) { now }
    }

    private suspend fun FuelReader.sample(): FuelSample = (read() as ObdResult.Success).value

    private companion object {
        /** 90 km/h, 2700 rpm, 50 kPa, 25 °C. */
        val CRUISING = arrayOf(0x0B to "32", 0x0C to "2A 30", 0x0D to "5A", 0x0F to "41")

        /** 80 km/h, 2200 rpm, 24 kPa: foot off the pedal, in gear. */
        val COASTING = arrayOf(0x0B to "18", 0x0C to "22 60", 0x0D to "50", 0x0F to "41")
    }
}
