package com.opencardiag.core.obd.fuel

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.opencardiag.core.obd.capture.VehicleCapture
import com.opencardiag.core.obd.capture.summarize
import org.junit.Test
import java.io.File

class FuelMathTest {
    /** 10 g/s of air is 0.680 g/s of petrol, 0.913 ml/s, 3.29 L/h. */
    @Test
    fun `fuel from air flow`() {
        assertThat(FuelMath.litresPerHour(10.0)).isWithin(0.01).of(3.29)
        assertThat(FuelMath.litresPerHour(0.0)).isEqualTo(0.0)
    }

    @Test
    fun `a rich mixture uses more fuel for the same air`() {
        val normal = FuelMath.litresPerHour(20.0)

        assertThat(FuelMath.litresPerHour(20.0, lambda = 0.8)).isWithin(0.001).of(normal * 1.25)
    }

    /** At 100 % load a 2-litre engine takes in 2 × 1.184 g per cycle, and does 25 cycles a second at 3000 rpm. */
    @Test
    fun `air from absolute load`() {
        assertThat(FuelMath.airFromLoad(100.0, 3000.0, 2.0)).isWithin(0.01).of(59.2)
        assertThat(FuelMath.airFromLoad(25.0, 3000.0, 2.0)).isWithin(0.01).of(14.8)
    }

    /** A 1.65-litre car at a steady 90 km/h burns about 5 to 6 litres an hour, which is 15 to 18 km/L. */
    @Test
    fun `fuel from manifold pressure on the highway`() {
        val air = FuelMath.airFromPressure(manifoldKpa = 50.0, intakeCelsius = 25.0, rpm = 2700.0, engineLitres = 1.648)

        assertThat(90 / FuelMath.litresPerHour(air)).isWithin(0.3).of(17.2)
    }

    @Test
    fun `cold air is denser`() {
        val cold = FuelMath.airFromPressure(50.0, 0.0, 2000.0, 1.6)
        val hot = FuelMath.airFromPressure(50.0, 40.0, 2000.0, 1.6)

        assertThat(cold / hot).isWithin(0.001).of(313.15 / 273.15)
    }

    @Test
    fun `volumetric efficiency grows with pressure and never goes negative`() {
        val expected = mapOf(0.0 to 0.0, 12.0 to 0.0, 31.0 to 0.591, 50.0 to 0.733, 101.0 to 0.85)

        for ((kpa, efficiency) in expected) {
            assertWithMessage("$kpa kPa").that(FuelMath.volumetricEfficiency(kpa)).isWithin(0.001).of(efficiency)
        }
    }

    /**
     * The only real car checked so far, warming up at idle. Petrol engines of this size idle at 0.7 to 1.1 L/h; a
     * constant volumetric efficiency of 0.85 would claim 1.2 to 1.3.
     */
    @Test
    fun `the real Dena idles at a plausible rate`() {
        val file = File("src/test/resources/captures/ikco-dena-bosch-me749-idle.json")
        val values =
            checkNotNull(VehicleCapture.fromJson(file.readText()))
                .summarize()
                .values
                .associate { it.definition.key to it.value }

        // The engines sold in this car: EF7 and XU7. Which one it has is unknown.
        for (engineLitres in listOf(1.648, 1.761)) {
            val air =
                FuelMath.airFromPressure(
                    manifoldKpa = values.getValue("intake_map"),
                    intakeCelsius = values.getValue("intake_air_temp"),
                    rpm = values.getValue("engine_rpm"),
                    engineLitres = engineLitres,
                )
            assertWithMessage("$engineLitres L").that(FuelMath.litresPerHour(air)).isWithin(0.1).of(0.89)
        }
    }
}
