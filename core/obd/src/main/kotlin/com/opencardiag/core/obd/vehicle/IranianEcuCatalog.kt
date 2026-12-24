package com.opencardiag.core.obd.vehicle

import com.opencardiag.core.obd.elm.ElmProtocol

enum class Confidence {
    /** From a single unofficial source (shop page, blog, third-party app README). */
    UNOFFICIAL,

    /** Sources disagree; try this profile but expect to fall back. */
    CONFLICTING,

    /** Verified against a captured session from a real vehicle. */
    VERIFIED,
}

/**
 * How to reach one engine ECU family over an ELM327 adapter.
 *
 * @param header physical-address header for `ATSH` (null = adapter default functional addressing).
 */
data class EcuProfile(
    val id: String,
    val ecuName: String,
    val vehicles: List<String>,
    val protocol: ElmProtocol,
    val header: String?,
    val confidence: Confidence,
)

/**
 * Engine ECUs found in Iranian cars, from the research in `features/02-vehicles-ecus-protocols.md`.
 *
 * Only entries marked [Confidence.VERIFIED] were seen on a real car. Mark one so only after adding a scan of that
 * car to the tests, with the protocol and header that scan used.
 */
object IranianEcuCatalog {
    private const val KWP_ECU_10 = "81 10 F1"
    private const val KWP_ECU_11 = "81 11 F1"
    private const val CAN_ENGINE = "7E0"

    val profiles: List<EcuProfile> =
        listOf(
            EcuProfile(
                id = "bosch_m797",
                ecuName = "Bosch M(E)7.9.7",
                vehicles = listOf("Pride", "Tiba", "Zamyad"),
                protocol = ElmProtocol.ISO_14230_4_KWP_FAST,
                header = KWP_ECU_11,
                confidence = Confidence.UNOFFICIAL,
            ),
            EcuProfile(
                id = "siemens_c1x",
                ecuName = "Siemens C11 / C12 / C13",
                vehicles = listOf("Pride", "Tiba"),
                protocol = ElmProtocol.ISO_14230_4_KWP_FAST,
                header = KWP_ECU_11,
                confidence = Confidence.UNOFFICIAL,
            ),
            EcuProfile(
                id = "siemens_cr3",
                ecuName = "Siemens CR3",
                vehicles = listOf("Runna", "Samand", "Soren", "Pride", "Tiba", "Saina"),
                protocol = ElmProtocol.ISO_15765_4_CAN_11BIT_500K,
                header = null,
                confidence = Confidence.CONFLICTING,
            ),
            EcuProfile(
                id = "bosch_me744",
                ecuName = "Bosch ME7.4.4",
                vehicles = listOf("Peugeot 405", "Pars", "Samand", "Peugeot 206"),
                protocol = ElmProtocol.ISO_14230_4_KWP_FAST,
                header = KWP_ECU_10,
                confidence = Confidence.UNOFFICIAL,
            ),
            EcuProfile(
                id = "bosch_me749",
                ecuName = "Bosch ME7.4.9",
                vehicles = listOf("Samand", "Soren", "Pars", "Peugeot 206"),
                protocol = ElmProtocol.ISO_14230_4_KWP_FAST,
                header = KWP_ECU_10,
                confidence = Confidence.UNOFFICIAL,
            ),
            // The same ECU as above, but reached with the adapter's default header; it answers from address 11, not 10.
            // Kept apart because the scans say nothing about the other cars.
            // Those scans found it by automatic detection.
            EcuProfile(
                id = "bosch_me749_dena",
                ecuName = "Bosch ME7.4.9",
                vehicles = listOf("Dena"),
                protocol = ElmProtocol.ISO_14230_4_KWP_FAST,
                header = null,
                confidence = Confidence.VERIFIED,
            ),
            EcuProfile(
                id = "siemens_c1x_ef7",
                ecuName = "Siemens C14 / C15 / C16",
                vehicles = listOf("Samand EF7", "Pars", "Peugeot 405"),
                protocol = ElmProtocol.ISO_14230_4_KWP_FAST,
                header = KWP_ECU_10,
                confidence = Confidence.UNOFFICIAL,
            ),
            EcuProfile(
                id = "sagem_s2000",
                ecuName = "Sagem / Valeo S2000",
                vehicles = listOf("Peugeot 405", "Pars", "Samand XU7", "Peugeot 206"),
                protocol = ElmProtocol.ISO_14230_4_KWP_FAST,
                header = KWP_ECU_10,
                confidence = Confidence.UNOFFICIAL,
            ),
            EcuProfile(
                id = "sagem_sl96",
                ecuName = "Sagem SL96",
                vehicles = listOf("Peykan", "Peugeot RD", "Pars", "Peugeot 405", "Samand XU7"),
                protocol = ElmProtocol.ISO_9141_2,
                header = "68 6A F1",
                confidence = Confidence.UNOFFICIAL,
            ),
            EcuProfile(
                id = "bosch_me17",
                ecuName = "Bosch ME17",
                vehicles = listOf("Dena Plus", "Peugeot 207", "Samand EF7 Turbo"),
                protocol = ElmProtocol.ISO_15765_4_CAN_11BIT_500K,
                header = CAN_ENGINE,
                confidence = Confidence.CONFLICTING,
            ),
            EcuProfile(
                id = "ezu",
                ecuName = "EZU",
                vehicles = listOf("Dena", "Soren Plus", "Tara"),
                protocol = ElmProtocol.ISO_15765_4_CAN_11BIT_500K,
                header = CAN_ENGINE,
                confidence = Confidence.UNOFFICIAL,
            ),
            EcuProfile(
                id = "valeo_j3x",
                ecuName = "Valeo J34P / J35",
                vehicles = listOf("Peugeot 206 SD", "Peugeot 207", "Peugeot 405 TU5"),
                protocol = ElmProtocol.ISO_15765_4_CAN_11BIT_500K,
                header = CAN_ENGINE,
                confidence = Confidence.UNOFFICIAL,
            ),
        )

    fun byId(id: String): EcuProfile? = profiles.firstOrNull { it.id == id }

    fun forVehicle(name: String): List<EcuProfile> =
        profiles.filter { p ->
            p.vehicles.any {
                it.equals(name, ignoreCase = true)
            }
        }

    /**
     * Order in which to try protocols when the user did not choose an ECU: automatic first, then the families
     * seen in Iranian cars (CAN, KWP fast init to ECU 0x10 and 0x11, ISO 9141).
     */
    val fallbackOrder: List<ProtocolAttempt> =
        listOf(
            ProtocolAttempt(ElmProtocol.AUTO, header = null),
            ProtocolAttempt(ElmProtocol.ISO_15765_4_CAN_11BIT_500K, header = null),
            ProtocolAttempt(ElmProtocol.ISO_14230_4_KWP_FAST, header = null),
            ProtocolAttempt(ElmProtocol.ISO_14230_4_KWP_FAST, header = KWP_ECU_10),
            ProtocolAttempt(ElmProtocol.ISO_14230_4_KWP_FAST, header = KWP_ECU_11),
            ProtocolAttempt(ElmProtocol.ISO_9141_2, header = null),
        )
}

data class ProtocolAttempt(val protocol: ElmProtocol, val header: String?) {
    companion object {
        fun from(profile: EcuProfile) = ProtocolAttempt(profile.protocol, profile.header)
    }
}
