package com.opencardiag.core.obd.obd

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MonitorTestDecoderTest {
    private fun payloads(vararg lines: String) = ObdFrames.payloads(lines.toList())

    @Test
    fun `CAN results carry their own scaling and limits`() {
        // Two tests of the bank 1 catalyst in one answer: 0.5 of at most 1.0, then 5.00 V with a 6.00 V minimum.
        val tests =
            MonitorTestDecoder.decodeCan(
                payloads("013", "0: 46 21 80 04 01 F4", "1: 00 00 03 E8 21 81 0C", "2: 01 F4 02 58 FF FF 00"),
            )

        assertThat(tests).hasSize(2)
        assertThat(tests[0].subject).isEqualTo(MonitorSubject.CATALYST)
        assertThat(tests[0].position).isEqualTo("B1")
        assertThat(tests[0].testId).isEqualTo(0x80)
        assertThat(tests[0].value).isWithin(1e-6).of(0.5)
        assertThat(tests[0].max).isWithin(1e-6).of(1.0)
        assertThat(tests[0].passed).isTrue()
        assertThat(tests[1].value).isWithin(1e-6).of(5.0)
        assertThat(tests[1].unit).isEqualTo("V")
        assertThat(tests[1].passed).isFalse()
    }

    @Test
    fun `signed and unknown scalings`() {
        val signed = MonitorTestDecoder.decodeCan(payloads("46 A2 0B 81 FF FE FF F0 00 10")).single()
        assertThat(signed.subject).isEqualTo(MonitorSubject.MISFIRE)
        assertThat(signed.position).isEqualTo("#1")
        assertThat(signed.value).isEqualTo(-2.0)
        assertThat(signed.passed).isTrue()

        val unknown = MonitorTestDecoder.decodeCan(payloads("46 E1 01 7E 01 00 00 00 FF FF")).single()
        assertThat(unknown.subject).isEqualTo(MonitorSubject.OTHER)
        assertThat(unknown.position).isEqualTo("E1")
        assertThat(unknown.value).isEqualTo(256.0)
        assertThat(unknown.unit).isNull()
    }

    @Test
    fun `sensor positions of the oxygen sensor monitors`() {
        fun position(monitor: String) =
            MonitorTestDecoder.decodeCan(payloads("46 $monitor 01 01 00 00 00 00 00 00")).single().position

        assertThat(listOf("01", "02", "05", "10").map(::position)).containsExactly("B1S1", "B1S2", "B2S1", "B4S4")
    }

    @Test
    fun `K-Line results have one limit whose direction is in the component byte`() {
        val answers = payloads("46 01 81 00 3C 00 14", "46 02 02 00 40 00 30")
        val (minimum, maximum) = MonitorTestDecoder.decodeKLine(answers)

        assertThat(minimum.position).isEqualTo("1")
        assertThat(minimum.min).isEqualTo(20.0)
        assertThat(minimum.max).isNull()
        assertThat(minimum.passed).isTrue()
        assertThat(maximum.max).isEqualTo(48.0)
        assertThat(maximum.passed).isFalse()
    }

    @Test
    fun `K-Line tests keep generic names unless the ECU is known to use the standard numbers`() {
        val test = MonitorTestDecoder.decodeKLine(payloads("46 21 85 0A F4 10 00")).single()

        assertThat(test.subject).isEqualTo(MonitorSubject.OTHER)
        assertThat(test.testId).isEqualTo(0x21)
        assertThat(test.passed).isFalse()
    }

    /** Regression: the Bosch ME7.4.9 fills its last line with zeros, which was shown as one more passed test. */
    @Test
    fun `filler lines are not results`() {
        val tests = MonitorTestDecoder.decodeKLine(payloads("46 02 00 00 00 00 00", "46 A1 00 00 00 FF FF"))

        assertThat(tests.map { it.testId }).containsExactly(0xA1)
    }

    @Test
    fun `mode 05 results, with the constants left out`() {
        val tests =
            MonitorTestDecoder.decodeOxygenSensor(
                payloads("45 01 01 5A", "45 05 01 0F 00 1E", "45 08 02 5A 78 FF", "45 07 10 14"),
            )

        assertThat(tests.map { it.testId }).containsExactly(5, 8, 7).inOrder()
        assertThat(tests.map { it.position }).containsExactly("B1S1", "B1S2", "B2S1").inOrder()
        assertThat(tests[0].value).isWithin(1e-6).of(0.06)
        assertThat(tests[0].unit).isEqualTo("s")
        assertThat(tests[1].passed).isFalse()
        assertThat(tests[2].min).isNull()
        assertThat(tests[2].passed).isTrue()
    }

    @Test
    fun `malformed answers are ignored`() {
        assertThat(MonitorTestDecoder.decodeCan(payloads("46", "46 21 80", "7F 06 12"))).isEmpty()
        assertThat(MonitorTestDecoder.decodeKLine(payloads("46 01 81 00", "7F 06 12"))).isEmpty()
        assertThat(MonitorTestDecoder.decodeOxygenSensor(payloads("45", "45 05 01", "7F 05 12"))).isEmpty()
    }
}
