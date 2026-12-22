package com.opencardiag.core.obd.obd

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class DtcMeaningsTest {
    /** Spot checks at the edges of each series, against the SAE J2012 titles. */
    @Test
    fun `series are lined up with the standard`() {
        val cases =
            listOf(
                Triple("P0011", DtcPart.CAMSHAFT_TIMING, DtcFault.ADVANCED) to "B1 A",
                Triple("P0025", DtcPart.CAMSHAFT_TIMING, DtcFault.RETARDED) to "B2 B",
                Triple("P0032", DtcPart.OXYGEN_SENSOR_HEATER, DtcFault.HIGH) to "B1S1",
                Triple("P0101", DtcPart.AIR_FLOW_SENSOR, DtcFault.RANGE) to null,
                Triple("P0118", DtcPart.COOLANT_TEMP_SENSOR, DtcFault.HIGH) to null,
                Triple("P0133", DtcPart.OXYGEN_SENSOR, DtcFault.SLOW) to "B1S1",
                Triple("P0141", DtcPart.OXYGEN_SENSOR_HEATER, DtcFault.CIRCUIT) to "B1S2",
                Triple("P0160", DtcPart.OXYGEN_SENSOR, DtcFault.NO_ACTIVITY) to "B2S2",
                Triple("P0174", DtcPart.FUEL_MIXTURE, DtcFault.LEAN) to "B2",
                Triple("P0204", DtcPart.INJECTOR, DtcFault.CIRCUIT) to "4",
                Triple("P0262", DtcPart.INJECTOR, DtcFault.HIGH) to "1",
                Triple("P0272", DtcPart.CYLINDER, DtcFault.BALANCE) to "4",
                Triple("P0304", DtcPart.CYLINDER, DtcFault.MISFIRE) to "4",
                Triple("P0339", DtcPart.CRANKSHAFT_SENSOR, DtcFault.INTERMITTENT) to "A",
                Triple("P0354", DtcPart.IGNITION_COIL, DtcFault.CIRCUIT) to "4",
                Triple("P0430", DtcPart.CATALYST, DtcFault.EFFICIENCY) to "B2",
                Triple("P0456", DtcPart.EVAP_SYSTEM, DtcFault.LEAK) to null,
                Triple("P0507", DtcPart.IDLE_SPEED, DtcFault.TOO_HIGH) to null,
                Triple("P0562", DtcPart.SYSTEM_VOLTAGE, DtcFault.TOO_LOW) to null,
                Triple("P0736", DtcPart.GEAR, DtcFault.WRONG_RATIO) to "R",
                Triple("P0773", DtcPart.SHIFT_SOLENOID, DtcFault.CIRCUIT) to "E",
                Triple("P2138", DtcPart.PEDAL_SENSOR, DtcFault.CORRELATION) to "D/E",
                Triple("P2309", DtcPart.IGNITION_COIL, DtcFault.LOW) to "4",
                Triple("U0121", DtcPart.ABS_UNIT, DtcFault.LOST) to null,
            )
        for ((expected, position) in cases) {
            val (code, part, fault) = expected
            assertWithMessage(code).that(DtcMeanings.of(DtcCode(code))).isEqualTo(DtcMeaning(part, position, fault))
        }
    }

    @Test
    fun `covers several hundred codes, none of them manufacturer-specific`() {
        assertThat(DtcMeanings.codes.size).isAtLeast(400)
        assertThat(DtcMeanings.codes.filter { DtcCode(it).isManufacturerSpecific }).isEmpty()
        assertThat(DtcMeanings.of(DtcCode("P1234"))).isNull()
    }

    @Test
    fun `area of codes without a meaning`() {
        assertThat(DtcMeanings.area(DtcCode("P0299"))).isEqualTo(DtcArea.FUEL_AIR)
        assertThat(DtcMeanings.area(DtcCode("P0398"))).isEqualTo(DtcArea.IGNITION)
        assertThat(DtcMeanings.area(DtcCode("P0AA6"))).isEqualTo(DtcArea.HYBRID)
        assertThat(DtcMeanings.area(DtcCode("P1398"))).isNull()
        assertThat(DtcMeanings.area(DtcCode("C0035"))).isNull()
    }
}
