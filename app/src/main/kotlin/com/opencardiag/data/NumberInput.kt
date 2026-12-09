package com.opencardiag.data

/**
 * Reads numbers as people type them: any script's digits (Persian ۱۲۳, Arabic ١٢٣) and thousands separators
 * (1,200,000 / 1.200.000 / ۱٬۲۰۰٬۰۰۰ / 1 200 000).
 */
object NumberInput {
    private const val DECIMAL = 10
    private val germanGrouping = Regex("""\d{1,3}(\.\d{3})+""")
    private val separators = setOf(',', '٬', '،', '\'', ' ', ' ', ' ', '_', '’')

    /** Replaces every Unicode decimal digit with its ASCII digit; other characters stay. */
    fun asciiDigits(text: String): String =
        text.map { c -> if (c.isDigit()) '0' + Character.digit(c, DECIMAL) else c }.joinToString("")

    /** A whole non-negative number, or null if the text is anything else. */
    fun parseLong(text: String): Long? {
        val ascii = asciiDigits(text.trim())
        // German groups with dots (35.000); a dot anywhere else is a decimal point, so not a whole number.
        val undotted = if (germanGrouping.matches(ascii)) ascii.replace(".", "") else ascii
        val cleaned = undotted.filterNot { it in separators }
        if (cleaned.isEmpty() || !cleaned.all { it in '0'..'9' }) return null
        return cleaned.toLongOrNull()
    }

    fun parseInt(text: String): Int? = parseLong(text)?.takeIf { it <= Int.MAX_VALUE }?.toInt()
}
