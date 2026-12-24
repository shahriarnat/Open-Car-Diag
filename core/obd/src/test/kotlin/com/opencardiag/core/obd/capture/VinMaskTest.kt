package com.opencardiag.core.obd.capture

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.obd.ObdDecoder
import com.opencardiag.core.obd.obd.ObdFrames
import org.junit.Test

/** All VINs here are made up. */
class VinMaskTest {
    private val vin = "NAAB31FE5HK123456"
    private val hex = vin.map { "%02X".format(it.code) }

    private val can =
        listOf(
            "014",
            "0: 49 02 01 ${hex.take(3).joinToString(" ")}",
            "1: ${hex.subList(3, 10).joinToString(" ")}",
            "2: ${hex.subList(10, 17).joinToString(" ")}",
        )
    private val kLine =
        (listOf("00", "00", "00") + hex).chunked(4).mapIndexed { i, bytes ->
            "49 02 0${i + 1} ${bytes.joinToString(" ")}"
        }

    @Test
    fun `keeps the model part and hides the serial number, in every answer format`() {
        val masked = "NAAB31FE5HK******"
        assertThat(VinMask.mask(vin)).isEqualTo(masked)
        for (answer in listOf(can, kLine)) {
            assertThat(VinMask.find(answer)).isEqualTo(vin)
            val lines = VinMask.mask(answer, isVinAnswer = true)
            assertThat(ObdDecoder.decodeVin(ObdFrames.payloads(lines))).isEqualTo(masked)
            assertThat(VinMask.mask(lines, isVinAnswer = true)).isEqualTo(lines)
        }
    }

    @Test
    fun `finds a VIN inside a manufacturer block without knowing it`() {
        val block = listOf("61 A0 00 ${hex.joinToString(" ")} 00 12")
        val masked = VinMask.mask(block)

        assertThat(masked.single()).endsWith("2A 2A 2A 2A 2A 2A 00 12")
        assertThat(VinMask.find(masked)).isNull()
    }

    @Test
    fun `hides a known serial number standing alone`() {
        val block = listOf("61 A0 ${hex.takeLast(6).joinToString(" ")} 00")
        assertThat(VinMask.mask(block, vin)).containsExactly("61 A0 2A 2A 2A 2A 2A 2A 00")
        assertThat(VinMask.maskSerial(block, vin)).containsExactly("61 A0 2A 2A 2A 2A 2A 2A 00")
        assertThat(VinMask.maskSerial(block, null)).isEqualTo(block)
    }

    @Test
    fun `hides all data of a VIN answer it can't make sense of`() {
        assertThat(VinMask.mask(listOf("49 02 01 4E 41 41 39"), isVinAnswer = true))
            .containsExactly("49 02 01 2A 2A 2A 2A")
        assertThat(VinMask.mask(listOf("7F 1A 12"), isVinAnswer = true)).containsExactly("7F 1A 12")
    }

    /** Otherwise nobody can tell from a scan that the ECU simply has no VIN. */
    @Test
    fun `filler in a VIN answer stays readable`() {
        val empty = listOf("49 02 01 00 00 00 FF", "49 02 02 FF FF FF FF", "49 02 03 20 20 2D 2D")
        assertThat(VinMask.mask(empty, isVinAnswer = true)).isEqualTo(empty)
        // Anything else may be part of a VIN in a form the app doesn't know.
        assertThat(VinMask.mask(listOf("49 02 01 00 6E 81 39"), isVinAnswer = true))
            .containsExactly("49 02 01 00 2A 2A 2A")
    }

    @Test
    fun `leaves other answers alone`() {
        val lines = listOf("41 0C 1A F8", "OK", "014")
        assertThat(VinMask.mask(lines, vin)).isEqualTo(lines)
    }
}
