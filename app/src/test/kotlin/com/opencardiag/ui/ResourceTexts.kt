package com.opencardiag.ui

import com.google.common.truth.Truth.assertWithMessage
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Reads the app's text resources without Android, to check that no language misses a text. */
internal object ResourceTexts {
    val languages = listOf("values", "values-fa", "values-de", "values-fr", "values-zh")

    fun assertNamed(
        file: String,
        expected: Map<String, List<String>>,
    ) {
        for (language in languages) {
            for ((name, keys) in expected) {
                val items = keyed(language, file).getValue(name)
                assertWithMessage("$language $name").that(items.keys).containsExactlyElementsIn(keys)
                assertWithMessage("$language $name").that(items.values.filter { it.isBlank() }).isEmpty()
            }
        }
    }

    /** The `KEY|text` arrays of one file, by array name. */
    fun keyed(
        language: String,
        file: String,
    ): Map<String, Map<String, String>> {
        val nodes =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(File("src/main/res/$language/$file"))
                .getElementsByTagName("string-array")
        return (0 until nodes.length).map { nodes.item(it) as Element }.associate { array ->
            val items = array.getElementsByTagName("item")
            val texts = (0 until items.length).map { items.item(it).textContent }
            array.getAttribute("name") to Labels.parseKeyedItems(texts.toTypedArray())
        }
    }
}
