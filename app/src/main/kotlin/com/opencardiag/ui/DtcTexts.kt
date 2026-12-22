package com.opencardiag.ui

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import com.opencardiag.R
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcMeanings

/**
 * Plain-language text for a trouble code, best source first: the hand-written description, then one built from the
 * code's part and fault, then only the area of the car it belongs to.
 */
class DtcTexts(
    private val descriptions: Map<String, String>,
    private val parts: Map<String, String>,
    private val faults: Map<String, String>,
    private val areas: Map<String, String>,
    private val patterns: Patterns,
) {
    /** [meaning] takes the part and the fault, [area] the area. */
    class Patterns(
        val meaning: (String, String) -> String,
        val area: (String) -> String,
        val manufacturer: String,
        val unknown: String,
    )

    fun describe(code: DtcCode): String =
        descriptions[code.value]
            ?: built(code)
            ?: DtcMeanings.area(code)?.let { areas[it.name] }?.let(patterns.area)
            ?: if (code.isManufacturerSpecific) patterns.manufacturer else patterns.unknown

    private fun built(code: DtcCode): String? {
        val meaning = DtcMeanings.of(code) ?: return null
        val part = parts[meaning.part.name] ?: return null
        val fault = faults[meaning.fault.name] ?: return null
        val position = meaning.position?.let { " " + Labels.isolate(it) }.orEmpty()
        return patterns.meaning(part + position, fault)
    }

    companion object {
        fun from(resources: Resources): DtcTexts {
            fun table(id: Int) = Labels.parseKeyedItems(resources.getStringArray(id))
            return DtcTexts(
                descriptions = table(R.array.dtc_descriptions),
                parts = table(R.array.dtc_parts),
                faults = table(R.array.dtc_faults),
                areas = table(R.array.dtc_areas),
                patterns =
                    Patterns(
                        meaning = { part, fault -> resources.getString(R.string.dtc_meaning, part, fault) },
                        area = { resources.getString(R.string.dtc_area_only, it) },
                        manufacturer = resources.getString(R.string.dtc_manufacturer_specific),
                        unknown = resources.getString(R.string.dtc_unknown_description),
                    ),
            )
        }
    }
}

@Composable
fun rememberDtcTexts(): DtcTexts {
    val resources = LocalResources.current
    return remember(resources) { DtcTexts.from(resources) }
}
