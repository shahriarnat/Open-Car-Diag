package com.opencardiag.core.obd.elm

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.transport.ObdTransport
import com.opencardiag.core.obd.transport.ScriptedTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Answers each command after a per-command delay, like a slow ECU behind a real adapter. Like a real ELM327 it
 * works on one command at a time, so a command's answer always comes after the answer of the one before it.
 */
private class DelayedTransport(
    private val scope: CoroutineScope,
    private val answers: Map<String, Pair<Duration, String>>,
) : ObdTransport {
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
    private var previous: Job? = null

    override suspend fun write(data: ByteArray) {
        val command = String(data, Charsets.US_ASCII).trim()
        val (wait, answer) = answers.getValue(command)
        val before = previous
        previous =
            scope.launch {
                before?.join()
                delay(wait)
                incoming.send("$answer\r\r>".toByteArray(Charsets.US_ASCII))
            }
    }

    override suspend fun read(): ByteArray = incoming.receive()

    override suspend fun close() = Unit
}

class ElmSessionTest {
    @Test
    fun `late answer after a timeout is not taken for the next command`() =
        runTest {
            val transport =
                DelayedTransport(
                    backgroundScope,
                    mapOf(
                        "010C" to (3.seconds to "41 0C 1A F8"),
                        "010D" to (0.seconds to "41 0D 3C"),
                    ),
                )
            val session = ElmSession(transport, defaultTimeout = 2.seconds)

            assertThat(session.send("010C")).isEqualTo(ElmResponse.Timeout)
            assertThat(session.send("010D")).isEqualTo(ElmResponse.Ok(listOf("41 0D 3C")))
            assertThat(session.send("010D")).isEqualTo(ElmResponse.Ok(listOf("41 0D 3C")))
        }

    /** Regression: leaving the live screen mid-request made the trouble-code screen read a sensor's answer. */
    @Test
    fun `answer to a cancelled command is not taken for the next command`() =
        runTest {
            val transport =
                DelayedTransport(
                    backgroundScope,
                    mapOf(
                        "010C" to (1.seconds to "41 0C 1A F8"),
                        "03" to (0.seconds to "43 01 33 00 00 00 00"),
                    ),
                )
            val session = ElmSession(transport, defaultTimeout = 2.seconds)

            val live = launch { session.send("010C") }
            delay(0.5.seconds)
            live.cancel()

            assertThat(session.send("03")).isEqualTo(ElmResponse.Ok(listOf("43 01 33 00 00 00 00")))
        }

    @Test
    fun `nobody else's command gets in between an exclusive batch`() =
        runTest {
            val transport = ScriptedTransport { "OK" }
            val session = ElmSession(transport)

            launch {
                session.exclusive { adapter ->
                    adapter.send("ATH1")
                    delay(1.seconds)
                    adapter.send("ATH0")
                }
            }
            delay(0.5.seconds)
            session.send("010C")

            assertThat(transport.sentCommands).containsExactly("ATH1", "ATH0", "010C").inOrder()
        }

    @Test
    fun `lost answer does not block later commands`() =
        runTest {
            val transport =
                ScriptedTransportWithLoss(lost = setOf("010C")) { cmd -> if (cmd == "010D") "41 0D 3C" else "NO DATA" }
            val session = ElmSession(transport, defaultTimeout = 2.seconds, resyncTimeout = 1.seconds)

            assertThat(session.send("010C")).isEqualTo(ElmResponse.Timeout)
            assertThat(session.send("010D")).isEqualTo(ElmResponse.Ok(listOf("41 0D 3C")))
        }

    @Test
    fun `traffic listener sees every exchange, timeouts and swallowed late answers`() =
        runTest {
            val transport =
                DelayedTransport(
                    backgroundScope,
                    mapOf(
                        "010C" to (3.seconds to "41 0C 1A F8"),
                        "010D" to (0.seconds to "41 0D 3C"),
                    ),
                )
            val events = mutableListOf<ElmTraffic>()
            val session = ElmSession(transport, defaultTimeout = 2.seconds, listener = events::add)

            session.send("010C")
            session.send("010D")

            assertThat(events)
                .containsExactly(
                    ElmTraffic.Sent("010C"),
                    ElmTraffic.TimedOut("010C", ""),
                    ElmTraffic.LateAnswer("010C", "41 0C 1A F8\r\r"),
                    ElmTraffic.Sent("010D"),
                    ElmTraffic.Received("010D", "41 0D 3C\r\r"),
                ).inOrder()
        }

    @Test
    fun `traffic listener sees a late answer that never completed`() =
        runTest {
            val transport = ScriptedTransportWithLoss(lost = setOf("010C")) { "41 0D 3C" }
            val events = mutableListOf<ElmTraffic>()
            val session =
                ElmSession(transport, defaultTimeout = 2.seconds, resyncTimeout = 1.seconds, listener = events::add)

            session.send("010C")
            session.send("010D")

            assertThat(events)
                .containsExactly(
                    ElmTraffic.Sent("010C"),
                    ElmTraffic.TimedOut("010C", ""),
                    ElmTraffic.Discarded("010C", ""),
                    ElmTraffic.Sent("010D"),
                    ElmTraffic.Received("010D", "41 0D 3C\r\r"),
                ).inOrder()
        }
}

/** Drops the answers of [lost] commands entirely, as when a Bluetooth packet is lost. */
private class ScriptedTransportWithLoss(
    private val lost: Set<String>,
    private val respond: (String) -> String,
) : ObdTransport {
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)

    override suspend fun write(data: ByteArray) {
        val command = String(data, Charsets.US_ASCII).trim()
        if (command !in lost) incoming.send("${respond(command)}\r\r>".toByteArray(Charsets.US_ASCII))
    }

    override suspend fun read(): ByteArray = incoming.receive()

    override suspend fun close() = Unit
}
