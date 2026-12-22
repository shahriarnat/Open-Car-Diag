package com.opencardiag.ui

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.opencardiag.core.obd.obd.DtcArea
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcFault
import com.opencardiag.core.obd.obd.DtcPart
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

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
    fun `every part, fault and area is named in every language`() {
        val expected =
            mapOf(
                "dtc_parts" to DtcPart.entries.map { it.name },
                "dtc_faults" to DtcFault.entries.map { it.name },
                "dtc_areas" to DtcArea.entries.map { it.name },
            )
        for (language in listOf("values", "values-fa", "values-de", "values-fr", "values-zh")) {
            val arrays = arrays(File("src/main/res/$language/dtc_meanings.xml"))
            for ((name, keys) in expected) {
                val items = Labels.parseKeyedItems(arrays.getValue(name).toTypedArray())
                assertWithMessage("$language $name").that(items.keys).containsExactlyElementsIn(keys)
                assertWithMessage("$language $name").that(items.values.filter { it.isBlank() }).isEmpty()
            }
        }
    }

    private fun arrays(file: File): Map<String, List<String>> {
        val nodes =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(file)
                .getElementsByTagName("string-array")
        return (0 until nodes.length).map { nodes.item(it) as Element }.associate { array ->
            val items = array.getElementsByTagName("item")
            array.getAttribute("name") to (0 until items.length).map { items.item(it).textContent }
        }
    }
}
