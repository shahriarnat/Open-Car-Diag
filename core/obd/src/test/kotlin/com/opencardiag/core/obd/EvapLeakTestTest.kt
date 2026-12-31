package com.opencardiag.core.obd

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.elm.ElmResponse
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.transport.ScriptedTransport
import kotlinx.coroutines.test.runTest
import org.junit.Test

class EvapLeakTestTest {
    @Test
    fun `starts on a car that offers the test`() =
        runTest {
            val transport = DemoVehicle().transport()
            assertThat(ObdClient(ElmSession(transport)).startEvapLeakTest()).isEqualTo(ObdResult.Success(Unit))
            assertThat(transport.sentCommands).containsExactly("0800", "08010000000000").inOrder()
        }

    @Test
    fun `actuates nothing on a car that doesn't offer it`() =
        runTest {
            for (answer in listOf("NO DATA", "7F 08 11", "48 00 00 00 00 00", "48 00 FF 00 00 00 00")) {
                val transport = ScriptedTransport { answer }
                assertThat(ObdClient(ElmSession(transport)).startEvapLeakTest()).isEqualTo(ObdResult.NotSupported)
                assertThat(transport.sentCommands).containsExactly("0800")
            }
        }

    @Test
    fun `a refusal is not reported as started`() =
        runTest {
            val transport = ScriptedTransport { if (it == "0800") "48 00 80 00 00 00" else "7F 08 22" }
            assertThat(ObdClient(ElmSession(transport)).startEvapLeakTest()).isEqualTo(ObdResult.NotSupported)
        }

    @Test
    fun `a silent car is a failure`() =
        runTest {
            val result = ObdClient(ElmSession(ScriptedTransport { null })).startEvapLeakTest()
            assertThat(result).isEqualTo(ObdResult.Failure(ElmResponse.Timeout))
        }
}
