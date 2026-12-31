package com.opencardiag.ui.lights

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.obd.DtcUrgency
import com.opencardiag.data.AdapterAvailability
import com.opencardiag.ui.ConnectionUi
import com.opencardiag.ui.DtcUiState
import com.opencardiag.ui.LinkKind
import com.opencardiag.ui.MainUiState
import com.opencardiag.ui.ResourceTexts
import org.junit.Test

class LightGuideTest {
    private val persian = texts("values-fa")
    private val english = texts("values")

    @Test
    fun `every light has exactly the texts it declares, in every language`() {
        fun with(detail: LightDetail) = WarningLight.entries.filter { detail in it.details }.map { it.name }
        val all = WarningLight.entries.map { it.name }

        ResourceTexts.assertNamed(
            "lights.xml",
            mapOf(
                "light_names" to all,
                "light_looks" to all,
                "light_meanings" to all,
                "light_actions" to WarningLight.entries.filter { it.urgency != null }.map { it.name },
                "light_causes" to with(LightDetail.CAUSES),
                "light_flashing" to with(LightDetail.FLASHING),
                "light_cars" to with(LightDetail.CARS),
                "light_colors" to LampColor.entries.map { it.name },
                "light_urgencies" to DtcUrgency.entries.map { it.name },
            ),
        )
    }

    @Test
    fun `every light has its own picture, and a color unless no source names one`() {
        assertThat(WarningLight.entries.map { it.icon }).containsNoDuplicates()
        assertThat(WarningLight.entries.filter { it.colors.isEmpty() }).containsExactly(WarningLight.WIPERS)
    }

    @Test
    fun `lights that mean danger tell the driver to stop and come first`() {
        val stop = WarningLight.entries.filter { it.urgency == DtcUrgency.STOP }

        assertThat(stop).containsExactly(
            WarningLight.OIL,
            WarningLight.COOLANT,
            WarningLight.STOP,
            WarningLight.BRAKE,
            WarningLight.DOORS,
        )
        assertThat(WarningLight.entries.take(stop.size)).isEqualTo(stop)
    }

    @Test
    fun `an empty search shows every light in order`() {
        assertThat(persian.find("", null)).isEqualTo(WarningLight.entries)
        assertThat(persian.find("  ", null)).isEqualTo(WarningLight.entries)
    }

    @Test
    fun `Persian is found however it is typed`() {
        val halfSpace = "\u200C"
        val spellings = listOf("مه شکن", "مهشکن", "مه${halfSpace}شکن")
        for (typed in spellings) {
            assertThat(persian.find(typed, null).take(2))
                .containsExactly(WarningLight.REAR_FOG, WarningLight.FRONT_FOG)
        }
        // Arabic kaf and yeh, as some keyboards type them.
        assertThat(persian.find("كليد", null)).contains(WarningLight.IMMOBILISER)
        assertThat(persian.find("باتري", null).first()).isEqualTo(WarningLight.BATTERY)
        // Without the madda of the alef.
        assertThat(persian.find("اچار", null).first()).isEqualTo(WarningLight.SERVICE)
    }

    @Test
    fun `a light is found by its shape, a message on the display and any order of words`() {
        assertThat(english.find("thermometer", null)).containsExactly(WarningLight.COOLANT)
        assertThat(english.find("lamps fault", null)).containsExactly(WarningLight.LAMP_FAULT)
        assertThat(english.find("FAULT lamps", null)).containsExactly(WarningLight.LAMP_FAULT)
        assertThat(english.find("spaceship", null)).isEmpty()
    }

    @Test
    fun `a match in the name comes before one in the explanation`() {
        // The stop light, the brake light and others mention these too.
        assertThat(english.find("abs", null).first()).isEqualTo(WarningLight.ABS)
        assertThat(english.find("oil", null).first()).isEqualTo(WarningLight.OIL)
    }

    @Test
    fun `the name of a car finds the lights with a note about it, and no others`() {
        val dena = WarningLight.entries.filter { "Dena" in english[it]?.cars.orEmpty() }

        assertThat(dena).containsAtLeast(WarningLight.OIL, WarningLight.CHECK_ENGINE, WarningLight.EBD)
        assertThat(english.find("dena", null)).containsExactlyElementsIn(dena)
        // Three letters that also appear where one Persian word ends and the next begins.
        assertThat(persian.find("دنا", null)).containsExactlyElementsIn(dena)
    }

    @Test
    fun `the lights and messages of the Dena are found as they are written on its cluster`() {
        assertThat(english.find("ebd", null).first()).isEqualTo(WarningLight.EBD)
        assertThat(persian.find("shift to p", null)).containsExactly(WarningLight.GEARBOX)
        assertThat(persian.find("press brake", null)).containsExactly(WarningLight.GEARBOX)
        assertThat(persian.find("", LampColor.RED)).contains(WarningLight.GEARBOX)
        assertThat(persian.find("cruise set", null)).containsExactly(WarningLight.CRUISE)
    }

    @Test
    fun `accents and case do not matter`() {
        assertThat(foldForSearch("Öldruck-Schalter")).isEqualTo("oldruck schalter")
        assertThat(texts("values-fr").find("cle", null)).contains(WarningLight.IMMOBILISER)
        assertThat(texts("values-zh").find("机油", null).first()).isEqualTo(WarningLight.OIL)
    }

    @Test
    fun `a light with two colors is found under both`() {
        assertThat(persian.find("", LampColor.RED)).contains(WarningLight.AIRBAG)
        assertThat(persian.find("", LampColor.AMBER)).contains(WarningLight.AIRBAG)
        assertThat(persian.find("", LampColor.BLUE)).containsExactly(WarningLight.HIGH_BEAM)
        assertThat(persian.find("کلید", LampColor.BLUE)).isEmpty()
    }

    @Test
    fun `a check engine light that was not read is never shown as off`() {
        val connected = ConnectionUi.Connected("ELM327", "CAN", LinkKind.DEMO)

        fun reading(
            connection: ConnectionUi,
            dtc: DtcUiState,
        ) = MainUiState(AdapterAvailability.NoBluetooth, connection = connection, dtc = dtc).milReading

        assertThat(reading(connected, DtcUiState())).isEqualTo(MilReading.UNREAD)
        assertThat(reading(connected, DtcUiState(loaded = true))).isEqualTo(MilReading.UNREAD)
        assertThat(reading(connected, DtcUiState(loading = true, milOn = false))).isEqualTo(MilReading.UNREAD)
        assertThat(reading(connected, DtcUiState(loaded = true, milOn = false))).isEqualTo(MilReading.OFF)
        assertThat(reading(connected, DtcUiState(loaded = true, milOn = true))).isEqualTo(MilReading.ON)
        // Codes of an earlier connection say nothing about now.
        assertThat(reading(ConnectionUi.Disconnected, DtcUiState(loaded = true, milOn = true)))
            .isEqualTo(MilReading.NOT_CONNECTED)
    }

    private fun texts(language: String): LightTexts {
        val arrays = ResourceTexts.keyed(language, "lights.xml")
        return LightTexts(
            lights =
                WarningLight.entries.associateWith { light ->
                    fun text(array: String) = arrays.getValue(array)[light.name]
                    LightText(
                        name = text("light_names").orEmpty(),
                        looks = text("light_looks").orEmpty(),
                        meaning = text("light_meanings").orEmpty(),
                        flashing = text("light_flashing"),
                        cars = text("light_cars"),
                    )
                },
            colors = arrays.getValue("light_colors"),
            urgencies = arrays.getValue("light_urgencies"),
        )
    }
}
