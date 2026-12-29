package com.opencardiag.ui.lights

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import com.opencardiag.R
import com.opencardiag.ui.Labels

/** What the guide says about one light. [action] is null for a light that only informs. */
data class LightText(
    val name: String,
    /** The symbol in words: many people know the picture, not the name. TalkBack reads it instead of the picture. */
    val looks: String,
    val meaning: String,
    val action: String? = null,
    val causes: String? = null,
    val flashing: String? = null,
    val cars: String? = null,
)

/** The words of the guide in the app's language, by enum name. */
class LightTexts(
    private val lights: Map<WarningLight, LightText>,
    val colors: Map<String, String>,
    val urgencies: Map<String, String>,
) {
    // Folded once: the search runs on every key press.
    private val names = lights.mapValues { (_, text) -> SearchText(text.name) }
    private val everything =
        lights.mapValues { (_, text) ->
            SearchText(listOfNotNull(text.name, text.looks, text.meaning, text.flashing, text.cars).joinToString(" "))
        }

    operator fun get(light: WarningLight): LightText? = lights[light]

    /** Lights that can have [color] and have every word of [query] in their texts; a match in the name comes first. */
    fun find(
        query: String,
        color: LampColor?,
    ): List<WarningLight> {
        val words = foldForSearch(query).split(' ').filter { it.isNotEmpty() }
        return WarningLight.entries
            .filter { light -> color == null || color in light.colors }
            .filter { light -> everything[light]?.hasAll(words) == true }
            .sortedBy { light -> if (names[light]?.hasAll(words) == true) 0 else 1 }
    }

    companion object {
        fun from(resources: Resources): LightTexts {
            fun table(id: Int) = Labels.parseKeyedItems(resources.getStringArray(id))
            val names = table(R.array.light_names)
            val looks = table(R.array.light_looks)
            val meanings = table(R.array.light_meanings)
            val actions = table(R.array.light_actions)
            val causes = table(R.array.light_causes)
            val flashing = table(R.array.light_flashing)
            val cars = table(R.array.light_cars)
            return LightTexts(
                lights =
                    WarningLight.entries.associateWith { light ->
                        val key = light.name
                        LightText(
                            name = names[key].orEmpty(),
                            looks = looks[key].orEmpty(),
                            meaning = meanings[key].orEmpty(),
                            action = actions[key],
                            causes = causes[key],
                            flashing = flashing[key],
                            cars = cars[key],
                        )
                    },
                colors = table(R.array.light_colors),
                urgencies = table(R.array.light_urgencies),
            )
        }
    }
}

@Composable
fun rememberLightTexts(): LightTexts {
    val resources = LocalResources.current
    return remember(resources) { LightTexts.from(resources) }
}
