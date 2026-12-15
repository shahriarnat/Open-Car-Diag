package com.opencardiag.core.obd.elm

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.ObdResult
import com.opencardiag.core.obd.transport.ScriptedTransport
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AdapterVoltageTest {
    @Test
    fun `parses ATRV answers`() {
        val cases =
            mapOf(
                listOf("12.6V") to 12.6,
                listOf("12.6 V") to 12.6,
                listOf("14.10V") to 14.1,
                listOf("12,4V") to 12.4,
                listOf("9V") to 9.0,
                listOf("  13.8v ") to 13.8,
                listOf("0.0V") to 0.0,
                listOf("OK") to null,
                listOf("?") to null,
                listOf("NO DATA") to null,
                listOf("12.6") to null,
                listOf("V") to null,
                listOf("41 42 37 6E") to null,
                listOf("99.9V") to null,
                listOf("-1.0V") to null,
                emptyList<String>() to null,
            )
        for ((lines, expected) in cases) {
            assertWithMessage(lines.toString()).that(AdapterVoltage.parse(lines)).isEqualTo(expected)
        }
    }

    @Test
    fun `client reads adapter voltage and maps failures`() =
        runTest {
            suspend fun read(answer: String?): ObdResult<Double> =
                ObdClient(ElmSession(ScriptedTransport { answer })).readAdapterVoltage()

            assertThat(read("12.6V")).isEqualTo(ObdResult.Success(12.6))
            assertThat(read("?")).isEqualTo(ObdResult.NotSupported)
            assertThat(read("OK")).isEqualTo(ObdResult.NotSupported)
            assertThat(read("NO DATA")).isEqualTo(ObdResult.NotSupported)
            assertThat(read(null)).isEqualTo(ObdResult.Failure(ElmResponse.Timeout))
        }
}
