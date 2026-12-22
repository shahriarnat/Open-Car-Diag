package com.opencardiag.core.obd.obd

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VehicleInfoTest {
    private fun payloads(vararg lines: String) = ObdFrames.payloads(lines.toList())

    @Test
    fun `support bitmaps with and without the extra byte`() {
        assertThat(SupportBitmap.decode(0x01, 0x20, payloads("41 20 80 00 00 01"))).containsExactly(0x21, 0x40)
        // CAN mode 09 and 06.
        assertThat(SupportBitmap.decode(0x09, 0x00, payloads("49 00 54 40 00 00"))).containsExactly(2, 4, 6, 10)
        // K-Line: message count, filler, sensor or frame number before the bitmap.
        assertThat(SupportBitmap.decode(0x09, 0x00, payloads("49 00 01 40 00 00 00"))).containsExactly(2)
        assertThat(SupportBitmap.decode(0x06, 0x00, payloads("46 00 FF C0 00 00 00"))).containsExactly(1, 2)
        assertThat(SupportBitmap.decode(0x02, 0x00, payloads("42 00 00 58 00 00 00"))).containsExactly(2, 4, 5)
    }

    @Test
    fun `support bitmaps of several ECUs are merged and other answers ignored`() {
        assertThat(SupportBitmap.decode(0x01, 0x00, payloads("41 00 80 00 00 00", "41 00 40 00 00 00")))
            .containsExactly(1, 2)
        assertThat(SupportBitmap.decode(0x01, 0x00, payloads("41 20 80 00 00 00", "41 00 80", "7F 01 12"))).isEmpty()
    }

    @Test
    fun `calibration ids on CAN and K-Line`() {
        val can =
            payloads("013", "0: 49 04 01 33 37 38", "1: 30 35 2D 52 41 41 2D", "2: 41 30 00 00 00 00 00")
        assertThat(VehicleInfoDecoder.calibrationIds(can, isCan = true)).containsExactly("37805-RAA-A0")

        // Lines may arrive in any order.
        val kLine =
            payloads("49 04 02 2D 43 41 4C", "49 04 01 44 45 4D 4F", "49 04 03 2D 31 30 30", "49 04 04 00 00 00 00")
        assertThat(VehicleInfoDecoder.calibrationIds(kLine, isCan = false)).containsExactly("DEMO-CAL-100")
    }

    @Test
    fun `calibration numbers and ECU names`() {
        assertThat(VehicleInfoDecoder.calibrationNumbers(payloads("49 06 01 1A 2B 3C 4D"), isCan = true))
            .containsExactly("1A2B3C4D")
        assertThat(VehicleInfoDecoder.ecuNames(payloads("49 0A 01 45 43 4D 00 2D 45 6E 67"), isCan = true))
            .containsExactly("ECM -Eng")
        assertThat(VehicleInfoDecoder.ecuNames(payloads("7F 09 12"), isCan = true)).isEmpty()
    }

    @Test
    fun `performance tracking pairs completions with conditions`() {
        val tracking =
            VehicleInfoDecoder.performance(
                VehicleInfoDecoder.PERFORMANCE_SPARK,
                payloads("49 08 01 00 78 01 5E", "49 08 02 00 50 00 6E", "49 08 03 00 01 00 02"),
                isCan = false,
            )

        assertThat(tracking).isEqualTo(
            PerformanceTracking(
                ignitionCycles = 350,
                conditionsMet = 120,
                ratios =
                    listOf(
                        PerformanceRatio(ReadinessMonitor.CATALYST, 1, 80, 110),
                        PerformanceRatio(ReadinessMonitor.CATALYST, 2, 1, 2),
                    ),
            ),
        )
        assertThat(VehicleInfoDecoder.performance(VehicleInfoDecoder.PERFORMANCE_SPARK, emptyList(), true)).isNull()
    }

    @Test
    fun `fuel types and standards`() {
        assertThat(listOf(0x01, 0x04, 0x06, 0x09, 0x11, 0x17, 0x00, 0xFF).map { FuelType.of(it) })
            .containsExactly(
                FuelType.PETROL,
                FuelType.DIESEL,
                FuelType.CNG,
                FuelType.BIFUEL,
                FuelType.HYBRID,
                FuelType.BIFUEL,
                null,
                null,
            ).inOrder()
        assertThat(obdStandardName(0x06)).isEqualTo("EOBD")
        assertThat(obdStandardName(0xFF)).isNull()
    }
}
