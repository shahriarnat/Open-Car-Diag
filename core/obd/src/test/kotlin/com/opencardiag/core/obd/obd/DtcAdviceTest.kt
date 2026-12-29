package com.opencardiag.core.obd.obd

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class DtcAdviceTest {
    private fun advice(code: String) = DtcAdvice.of(DtcCode(code))

    @Test
    fun `every code with a meaning has causes and checks`() {
        for (code in DtcMeanings.codes) {
            val advice = advice(code)
            assertWithMessage(code).that(advice).isNotNull()
            assertWithMessage(code).that(advice?.causes).isNotEmpty()
            assertWithMessage(code).that(advice?.checks).isNotEmpty()
        }
    }

    @Test
    fun `common codes get the advice that fits`() {
        val expected =
            mapOf(
                "P0100" to DtcAdvice.AIR_FLOW,
                "P0118" to DtcAdvice.COOLANT_SENSOR,
                "P0128" to DtcAdvice.RUNS_COLD,
                "P0171" to DtcAdvice.LEAN,
                "P0172" to DtcAdvice.RICH,
                "P0170" to DtcAdvice.MIXTURE,
                "P0133" to DtcAdvice.OXYGEN_SENSOR,
                "P0135" to DtcAdvice.OXYGEN_HEATER,
                "P2195" to DtcAdvice.OXYGEN_SENSOR,
                "P0201" to DtcAdvice.INJECTOR,
                "P0217" to DtcAdvice.OVERHEATING,
                "P0302" to DtcAdvice.MISFIRE,
                "P0263" to DtcAdvice.MISFIRE,
                "P0335" to DtcAdvice.ENGINE_POSITION,
                "P0420" to DtcAdvice.CATALYST,
                "P0443" to DtcAdvice.VAPOUR_VALVE,
                "P0455" to DtcAdvice.FUEL_VAPOUR,
                "P0562" to DtcAdvice.CHARGING,
                "P0700" to DtcAdvice.GEARBOX,
                "U0121" to DtcAdvice.NETWORK,
                "U0151" to DtcAdvice.AIRBAG,
            )
        for ((code, advice) in expected) assertWithMessage(code).that(advice(code)).isEqualTo(advice)
    }

    @Test
    fun `only overheating asks to stop at once, and a misfire warns about the flashing light`() {
        assertThat(DtcAdvice.entries.filter { it.urgency == DtcUrgency.STOP }).containsExactly(DtcAdvice.OVERHEATING)
        assertThat(DtcAdvice.MISFIRE.caution).isEqualTo(DtcCaution.FLASHING_LIGHT)
    }

    /** An unknown code must not look harmless. */
    @Test
    fun `codes the app can't explain get no advice`() {
        for (code in listOf("P1171", "P0398", "C0035", "B1000")) assertWithMessage(code).that(advice(code)).isNull()
    }
}
