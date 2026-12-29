package com.opencardiag.ui.lights

import java.text.Normalizer
import java.util.Locale

/** A text prepared for searching. */
internal class SearchText(
    text: String,
) {
    private val folded = foldForSearch(text)

    // Persian writes the same compound joined, split or half-spaced, so its words are also looked up without spaces.
    // Not the short ones: the end of one word and the start of the next would look like them.
    private val joined = folded.replace(" ", "")

    fun hasAll(words: List<String>): Boolean =
        words.all { word ->
            word in folded || (word.length >= MIN_JOINED && word.any { it in ARABIC_SCRIPT } && word in joined)
        }
}

private const val MIN_JOINED = 4
private val ARABIC_SCRIPT = '\u0600'..'\u06FF'
private const val ARABIC_YEH = '\u064A'
private const val ALEF_MAKSURA = '\u0649'
private const val PERSIAN_YEH = '\u06CC'
private const val ARABIC_KAF = '\u0643'
private const val PERSIAN_KAF = '\u06A9'

/** Accents and vowel marks, invisible characters such as the half-space, and the stretching line (tatweel). */
private val IGNORED = Regex("[\\p{Mn}\\p{Cf}\u0640]+")
private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

/** The same text whichever keyboard typed it: no case, accents or half-spaces, and Persian forms of Arabic letters. */
internal fun foldForSearch(text: String): String =
    Normalizer
        .normalize(text, Normalizer.Form.NFKD)
        .replace(IGNORED, "")
        .lowercase(Locale.ROOT)
        .replace(ARABIC_YEH, PERSIAN_YEH)
        .replace(ALEF_MAKSURA, PERSIAN_YEH)
        .replace(ARABIC_KAF, PERSIAN_KAF)
        .replace(SEPARATORS, " ")
        .trim()
