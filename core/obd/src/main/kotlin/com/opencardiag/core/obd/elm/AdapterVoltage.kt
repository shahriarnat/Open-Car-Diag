package com.opencardiag.core.obd.elm

/** Parser for the `ATRV` answer, e.g. `12.6V`. Some clones add a space before the unit or a comma decimal. */
object AdapterVoltage {
    private val pattern = Regex("""^(\d{1,2}(?:[.,]\d{1,3})?)\s*V$""")

    /** Anything above this is not a car battery: a garbage answer. */
    const val MAX_VOLTS = 30.0

    /** Volts from the first line, or null for `OK`, `?`, garbage or an impossible value. */
    fun parse(lines: List<String>): Double? {
        val match = pattern.matchEntire(lines.firstOrNull()?.trim()?.uppercase() ?: return null) ?: return null
        // String.toDouble() is locale-independent; only the separator needs normalizing.
        val volts = match.groupValues[1].replace(',', '.').toDouble()
        return volts.takeIf { it in 0.0..MAX_VOLTS }
    }
}
