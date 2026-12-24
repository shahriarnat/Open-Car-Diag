package com.opencardiag.core.obd.vehicle

/**
 * Engine ECUs the app recognises by their calibration ID (mode 09). Add one only with a scan of a real car in the
 * tests.
 *
 * @param usesStandardTestIds on K-Line, mode 06 test numbers are up to the manufacturer. True when this ECU was seen to
 *   number them like the monitors of CAN cars (SAE J1979), so its self-tests can be named.
 */
enum class KnownEcu(
    val displayName: String,
    private val calibrationPrefix: String,
    val usesStandardTestIds: Boolean,
) {
    BOSCH_ME749("Bosch ME7.4.9", "ME749", usesStandardTestIds = true),
    ;

    companion object {
        fun of(calibrationIds: List<String>): KnownEcu? =
            entries.firstOrNull { ecu -> calibrationIds.any { it.startsWith(ecu.calibrationPrefix) } }
    }
}
