package com.opencardiag.ui

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.obd.DtcAdvice
import com.opencardiag.core.obd.obd.DtcArea
import com.opencardiag.core.obd.obd.DtcCause
import com.opencardiag.core.obd.obd.DtcCaution
import com.opencardiag.core.obd.obd.DtcCheck
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcFault
import com.opencardiag.core.obd.obd.DtcPart
import com.opencardiag.core.obd.obd.DtcUrgency
import org.junit.Test

class DtcTextsTest {
    private val texts =
        DtcTexts(
            descriptions = mapOf("P0133" to "hand-written"),
            parts = mapOf("INJECTOR" to "Injector", "CYLINDER" to "Cylinder"),
            faults = mapOf("LOW" to "signal too low"),
            areas = mapOf("IGNITION" to "ignition"),
            patterns = DtcTexts.Patterns({ part, fault -> "$part: $fault" }, { "area $it" }, "maker", "unknown"),
        )

    @Test
    fun `the most exact text wins`() {
        fun text(code: String) = texts.describe(DtcCode(code))

        assertThat(text("P0133")).isEqualTo("hand-written")
        assertThat(text("P0264")).isEqualTo("Injector ${Labels.isolate("2")}: signal too low")
        assertThat(text("P0398")).isEqualTo("area ignition")
        assertThat(text("P1398")).isEqualTo("maker")
        assertThat(text("C0035")).isEqualTo("unknown")
    }

    @Test
    fun `every urgency, caution, cause and check has a text in every language`() {
        ResourceTexts.assertNamed(
            "dtc_advice.xml",
            mapOf(
                "dtc_urgencies" to DtcUrgency.entries.map { it.name },
                "dtc_cautions" to DtcCaution.entries.map { it.name },
                "dtc_causes" to DtcCause.entries.map { it.name },
                "dtc_checks" to DtcCheck.entries.map { it.name },
            ),
        )
    }

    @Test
    fun `every code with its own description has advice`() {
        val codes = ResourceTexts.keyed("values", "dtc_descriptions.xml").getValue("dtc_descriptions").keys

        assertThat(codes.filter { DtcAdvice.of(DtcCode(it)) == null }).isEmpty()
    }

    @Test
    fun `every part, fault and area is named in every language`() {
        ResourceTexts.assertNamed(
            "dtc_meanings.xml",
            mapOf(
                "dtc_parts" to DtcPart.entries.map { it.name },
                "dtc_faults" to DtcFault.entries.map { it.name },
                "dtc_areas" to DtcArea.entries.map { it.name },
            ),
        )
    }
}
