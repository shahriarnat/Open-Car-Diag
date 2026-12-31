package com.opencardiag.core.obd.capture

import com.opencardiag.core.obd.elm.ElmCommands
import com.opencardiag.core.obd.elm.ElmResponse
import com.opencardiag.core.obd.elm.ElmSession
import kotlinx.coroutines.yield
import kotlin.time.Duration

/**
 * The only requests a scan may send. Everything here reads; services that clear, write, actuate, reset, unlock or
 * change the diagnostic session of an ECU (04, 08, 10, 11, 14, 27, 28, 2E, 2F, 30, 31, 3B, …) are not on the list and
 * must never be added.
 */
object ReadOnlyCommands {
    private val adapterCommands =
        listOf("ATI", "AT@1", "ATDP", "ATDPN", "ATRV", "ATH0", "ATH1", "STI", "ATSH")

    private val services =
        setOf(
            // SAE J1979: live data, freeze frame, codes, self-test results, vehicle information.
            "01",
            "02",
            "03",
            "05",
            "06",
            "07",
            "09",
            "0A",
            // KWP2000: codes, identification, data blocks.
            "18",
            "1A",
            "21",
            // UDS: codes, data by identifier.
            "19",
            "22",
        )

    fun isAllowed(command: String): Boolean =
        if (command.startsWith("AT") || command.startsWith("ST")) {
            // ATSH takes an address; the others take nothing.
            adapterCommands.any { command == it || (it == "ATSH" && command.startsWith(it)) }
        } else {
            command.take(2) in services
        }
}

/** Several requests in a row failed: the ignition was probably switched off. */
internal class CarSilentException : Exception("the car stopped answering")

/**
 * Sends the scan's requests and keeps every answer.
 *
 * @param awaitTurn suspends while something more urgent needs the link.
 */
internal class ExchangeRecorder(
    private val clock: () -> Long,
    private val awaitTurn: suspend () -> Unit = {},
) {
    private val recorded = mutableListOf<CapturedExchange>()
    private var failuresInARow = 0

    val exchanges: List<CapturedExchange> get() = recorded.toList()

    /**
     * @param keep decides after the answer whether it is worth storing.
     * @throws CarSilentException when the car has stopped answering altogether.
     */
    suspend fun ask(
        link: ElmCommands,
        step: ScanStep,
        command: String,
        timeout: Duration? = null,
        header: String? = null,
        keep: (ElmResponse) -> Boolean = { true },
    ): ElmResponse {
        check(ReadOnlyCommands.isAllowed(command)) { "a scan must not send $command" }
        // Never inside an exclusive batch: whoever is waited for may itself be waiting for that batch to end.
        if (link is ElmSession) giveWay()
        val started = clock()
        val answer = link.send(command, timeout)
        if (keep(answer)) {
            recorded +=
                CapturedExchange(
                    step = step,
                    command = command,
                    status = answer.status,
                    lines = (answer as? ElmResponse.Ok)?.lines.orEmpty(),
                    ms = clock() - started,
                    header = header,
                    error = (answer as? ElmResponse.Error)?.kind?.name,
                )
        }
        val failed = answer == ElmResponse.Timeout || answer is ElmResponse.Error
        failuresInARow = if (failed) failuresInARow + 1 else 0
        if (failuresInARow >= MAX_FAILURES) throw CarSilentException()
        return answer
    }

    /** @throws CarSilentException unless the car still answers the most basic request, sent the normal way. */
    suspend fun requireCar(
        session: ElmSession,
        step: ScanStep,
    ) {
        val answer = ask(session, step, "0100", ElmSession.SEARCH_TIMEOUT) { false }
        if (answer !is ElmResponse.Ok) throw CarSilentException()
    }

    /** Lets others use the link first. Called before each request, and before each batch of them. */
    suspend fun giveWay() {
        // Hundreds of requests to a fast link (the demo car) would otherwise never let a disconnect or the UI run.
        yield()
        awaitTurn()
    }

    private companion object {
        const val MAX_FAILURES = 5
    }
}
