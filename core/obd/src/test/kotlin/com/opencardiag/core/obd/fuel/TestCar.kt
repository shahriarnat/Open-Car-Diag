package com.opencardiag.core.obd.fuel

import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.obd.fmt
import com.opencardiag.core.obd.transport.ScriptedTransport
import com.opencardiag.core.obd.vehicle.ProtocolAttempt

/** A car that supports exactly the PIDs in [data], given as the hex data bytes after `41 xx`. Null never answers. */
internal class TestCar(
    vararg data: Pair<Int, String?>,
    private val protocol: ElmProtocol = ElmProtocol.ISO_14230_4_KWP_FAST,
) {
    val data = mutableMapOf(*data)
    private val transport = ScriptedTransport { respond(it) }
    val asked: MutableList<String> get() = transport.sentCommands

    suspend fun connect(): ObdClient {
        val client = ObdClient(ElmSession(transport))
        checkNotNull(client.connect(listOf(ProtocolAttempt(protocol, header = null))))
        asked.clear()
        return client
    }

    private fun respond(command: String): String? {
        if (command.startsWith("AT")) return "OK"
        val pid = command.removePrefix("01").toInt(radix = 16)
        if (pid % SUPPORT_STEP == 0) return fmt("41 %02X %08X", pid, supportedAfter(pid))
        return if (pid in data) data[pid]?.let { fmt("41 %02X %s", pid, it) } else "NO DATA"
    }

    private fun supportedAfter(base: Int): Long =
        (1..SUPPORT_STEP).fold(0L) { bits, offset ->
            val supported = if (offset == SUPPORT_STEP) data.keys.any { it > base + offset } else base + offset in data
            (bits shl 1) or (if (supported) 1 else 0)
        }

    private companion object {
        const val SUPPORT_STEP = 0x20
    }
}
