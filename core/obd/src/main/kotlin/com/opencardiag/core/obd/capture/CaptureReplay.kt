package com.opencardiag.core.obd.capture

import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.transport.ScriptedTransport

/**
 * A captured car behind a simulated adapter: answers every recorded request as the real car did, so new decoders and
 * screens can be tried on it without the car. Requests that weren't recorded get `NO DATA`.
 *
 * A request recorded several times gives its answers in turn, then keeps giving the last one.
 */
class CaptureReplay(private val capture: VehicleCapture) {
    private data class Key(val header: String?, val command: String)

    private val answers: Map<Key, List<CapturedExchange>> =
        capture.exchanges.filter { it.step != ScanStep.ECUS }.groupBy { Key(it.header, it.command) }

    /** A scan stores only the first refusal (`7F …`) of each service; the real car refused the rest the same way. */
    private val refusals: Map<Key, CapturedExchange> =
        capture.exchanges
            .filter { it.lines.firstOrNull()?.startsWith("7F") == true }
            .associateBy { Key(it.header, it.command.take(2)) }
    private val withHeaders = capture.exchanges.filter { it.step == ScanStep.ECUS }.associateBy { it.command }

    private val given = mutableMapOf<Key, Int>()
    private var header: String? = null
    private var headersOn = false
    private var protocol = ElmProtocol.AUTO.code

    fun transport(): ScriptedTransport = ScriptedTransport { respond(it) }

    fun respond(command: String): String {
        val cmd = command.uppercase().replace(" ", "")
        return when {
            cmd == "ATZ" -> reset()
            cmd == "ATH1" || cmd == "ATH0" -> "OK".also { headersOn = cmd == "ATH1" }
            cmd.startsWith("ATSP") -> "OK".also { protocol = cmd.last() }
            cmd.startsWith("ATSH") -> "OK".also { header = cmd.removePrefix("ATSH") }
            cmd == "ATDPN" -> "A${capture.protocol.code}"
            cmd.startsWith("AT") -> recorded(cmd) ?: "OK"
            protocol != ElmProtocol.AUTO.code && protocol != capture.protocol.code -> "UNABLE TO CONNECT"
            headersOn && cmd in withHeaders -> withHeaders.getValue(cmd).text()
            else -> recorded(cmd) ?: "NO DATA"
        }
    }

    private fun reset(): String {
        header = null
        headersOn = false
        return answers[Key(null, "ATI")]
            ?.first()
            ?.lines
            ?.firstOrNull() ?: "ELM327 v1.5"
    }

    private fun recorded(command: String): String? {
        val key = Key(header, command).takeIf { it in answers } ?: Key(null, command)
        val turns = answers[key] ?: return refusals[Key(header, command.take(2))]?.text()
        val turn = given.getOrDefault(key, 0)
        given[key] = turn + 1
        return turns[turn.coerceAtMost(turns.lastIndex)].text()
    }

    private fun CapturedExchange.text(): String =
        when (status) {
            ExchangeStatus.OK -> lines.joinToString("\r")
            ExchangeStatus.UNKNOWN_COMMAND -> "?"
            else -> "NO DATA"
        }
}
