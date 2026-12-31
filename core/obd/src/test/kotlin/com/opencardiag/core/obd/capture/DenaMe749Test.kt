package com.opencardiag.core.obd.capture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.obd.FuelControl
import com.opencardiag.core.obd.obd.MonitorSubject
import com.opencardiag.core.obd.vehicle.KnownEcu
import org.junit.Test
import java.io.File

/** What the app must understand of the first real car it met: an IKCO Dena with a Bosch ME7.4.9, on K-Line. */
class DenaMe749Test {
    private val engineOff = load("ikco-dena-bosch-me749-engine-off.json")
    private val idle = load("ikco-dena-bosch-me749-idle.json")

    @Test
    fun `both scans are of the same control unit`() {
        for (capture in listOf(engineOff, idle)) {
            assertThat(capture.protocol).isEqualTo(ElmProtocol.ISO_14230_4_KWP_FAST)
            // Reached with the adapter's default header.
            assertThat(capture.header).isNull()
            assertThat(capture.ecus).containsExactly(EcuAddress("11", "8111F1"))
            assertThat(capture.summarize().calibrationIds).containsExactly("ME749S6DEU4-SPD")
            assertThat(capture.summarize().ecu).isEqualTo(KnownEcu.BOSCH_ME749)
        }
    }

    @Test
    fun `values at idle`() {
        val expected =
            mapOf(
                "engine_rpm" to 840.5,
                "vehicle_speed" to 0.0,
                "coolant_temp" to 37.0,
                "intake_air_temp" to 13.0,
                "intake_map" to 31.0,
                "engine_load" to 21.2,
                "stft_b1" to 6.25,
                "ltft_b1" to 2.3,
                "timing_advance" to 8.0,
                "throttle" to 12.9,
                "lambdawide_b1s1" to 0.995,
                "ltftrear_b1" to -0.8,
            )
        val values = idle.summarize().values.associate { it.definition.key to it.value }

        for ((key, value) in expected) assertWithMessage(key).that(values[key] ?: Double.NaN).isWithin(0.05).of(value)
    }

    @Test
    fun `values with the engine off`() {
        val values = engineOff.summarize().values.associate { it.definition.key to it.value }

        assertThat(values["engine_rpm"]).isEqualTo(0.0)
        assertThat(values["coolant_temp"]).isEqualTo(12.0)
        // The manifold is at the pressure of the outside air.
        assertThat(values["intake_map"]).isEqualTo(101.0)
    }

    @Test
    fun `the mixture is only controlled while the engine runs`() {
        assertThat(idle.summarize().fuelControl).isEqualTo(FuelControl.CLOSED)
        assertThat(engineOff.summarize().fuelControl).isNull()
    }

    @Test
    fun `the catalyst code is pending, not stored`() {
        for (summary in listOf(engineOff.summarize(), idle.summarize())) {
            assertThat(summary.stored).isEmpty()
            assertThat(summary.permanent).isEmpty()
            assertThat(summary.pending.map { it.value }).containsExactly("P0420")
        }
    }

    /** This ECU numbers its tests like the monitors of CAN cars; the one that fails agrees with the pending code. */
    @Test
    fun `self-tests are named, and only the catalyst failed`() {
        val tests = idle.summarize().tests

        assertThat(tests.map { it.subject to it.position })
            .containsExactly(
                MonitorSubject.OXYGEN_SENSOR to "B1S1",
                MonitorSubject.OXYGEN_SENSOR to "B1S1",
                MonitorSubject.OXYGEN_SENSOR to "B1S1",
                MonitorSubject.OXYGEN_SENSOR to "B1S2",
                MonitorSubject.OXYGEN_SENSOR to "B1S2",
                MonitorSubject.CATALYST to "B1",
                MonitorSubject.OXYGEN_SENSOR_HEATER to "B1S1",
                MonitorSubject.OXYGEN_SENSOR_HEATER to "B1S2",
                MonitorSubject.MISFIRE to null,
            )
        // Tests of one sensor can be told apart.
        assertThat(tests.map { Triple(it.subject, it.position, it.testId) }).containsNoDuplicates()

        val failed = tests.single { !it.passed }
        assertThat(failed.subject).isEqualTo(MonitorSubject.CATALYST)
        assertThat(failed.testId).isEqualTo(5)
        assertThat(failed.value).isEqualTo(2804.0)
        assertThat(failed.min).isEqualTo(4096.0)
        assertThat(failed.unit).isNull()
    }

    /** It refuses the KWP2000 services 1A, 18 and 21, so there is no manufacturer data to learn. */
    @Test
    fun `nothing the car said is left undecoded`() {
        assertThat(engineOff.summarize().undecoded).isEmpty()
        assertThat(idle.summarize().undecoded).isEmpty()
    }

    private fun load(name: String): VehicleCapture =
        checkNotNull(VehicleCapture.fromJson(File("src/test/resources/captures/$name").readText()))
}
