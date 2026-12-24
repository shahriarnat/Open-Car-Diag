package com.opencardiag.core.obd.transport

import com.google.common.truth.Truth.assertWithMessage
import com.opencardiag.core.obd.obd.ObdDecoder
import com.opencardiag.core.obd.obd.ObdFrames
import com.opencardiag.core.obd.obd.Pids
import org.junit.Test

class DemoVehicleTest {
    /** Regression: the demo car claimed fuel trims (0x06, 0x07) in 0100 but answered NO DATA, showing "—". */
    @Test
    fun everyClaimedPidThatTheAppKnowsGetsADecodableAnswer() {
        checkClaims(DemoVehicle())
        checkClaims(DemoVehicle(driving = true))
    }

    private fun checkClaims(car: DemoVehicle) {
        val supported =
            listOf(0x00, 0x20, 0x40).flatMap { base ->
                val answer = car.respond(Pids.supportedPidsCommand(base))
                ObdDecoder.decodeSupportedPids(base, ObdFrames.payloads(listOf(answer)))
            }

        Pids.all.filter { it.pid in supported }.forEach { definition ->
            val answer = car.respond(definition.requestCommand)
            val value = ObdDecoder.decodePid(definition, ObdFrames.payloads(listOf(answer)))
            assertWithMessage("PID %s answered '%s'", definition.key, answer).that(value).isNotNull()
        }
    }
}
