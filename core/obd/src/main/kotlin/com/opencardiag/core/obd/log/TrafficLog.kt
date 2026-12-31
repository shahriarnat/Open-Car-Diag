package com.opencardiag.core.obd.log

import com.opencardiag.core.obd.capture.VinMask
import com.opencardiag.core.obd.elm.ElmTraffic
import com.opencardiag.core.obd.elm.ElmTrafficListener
import com.opencardiag.core.obd.obd.ObdDecoder
import com.opencardiag.core.obd.obd.ObdFrames
import com.opencardiag.core.obd.obd.fmt

/**
 * Records the raw adapter traffic of one connection attempt, for bug reports and test fixtures.
 *
 * Everything up to [markConnected] is kept (the connection phase is what usually needs debugging); after that only
 * the newest [ringCapacity] entries are kept, so a long live session can't grow without bound. VIN answers are
 * masked when [render]ed; only the manufacturer prefix (WMI) stays. Nothing is written to Logcat.
 *
 * @param clock monotonic milliseconds.
 */
class TrafficLog(
    private val clock: () -> Long,
    private val ringCapacity: Int = DEFAULT_RING_CAPACITY,
    private val pinnedCapacity: Int = DEFAULT_PINNED_CAPACITY,
) : ElmTrafficListener {
    private class Entry(
        val atMs: Long,
        val text: String,
    )

    private val startMs = clock()
    private val pinned = mutableListOf<Entry>()
    private val ring = ArrayDeque<Entry>()
    private var connected = false
    private var dropped = 0
    private var lastSentMs = startMs

    val isEmpty: Boolean @Synchronized get() = pinned.isEmpty() && ring.isEmpty()

    @Synchronized
    override fun onTraffic(event: ElmTraffic) {
        val now = clock()
        val text =
            when (event) {
                is ElmTraffic.Sent -> {
                    lastSentMs = now
                    "> ${event.command}"
                }

                is ElmTraffic.Received -> {
                    answer("< (${now - lastSentMs} ms)", event.command, event.raw)
                }

                is ElmTraffic.TimedOut -> {
                    answer("! timeout after ${now - lastSentMs} ms; partial answer:", event.command, event.partial)
                }

                is ElmTraffic.LateAnswer -> {
                    answer("! late answer to ${event.command}, discarded:", event.command, event.raw)
                }

                is ElmTraffic.Discarded -> {
                    answer("! late answer to ${event.command} never completed, cleared:", event.command, event.partial)
                }
            }
        add(Entry(now, text))
    }

    /** A line from the app, e.g. why the connection failed. Must not contain personal data. */
    @Synchronized
    fun note(text: String) = add(Entry(clock(), "# $text"))

    /** Ends the connection phase: later entries go to the ring. */
    @Synchronized
    fun markConnected() {
        if (connected) return
        connected = true
        pinned += Entry(clock(), "# connected; from here on only the newest $ringCapacity entries are kept")
    }

    /** Plain text. [header] lines (app version, Android version, ...) come first, each prefixed with `#`. */
    @Synchronized
    fun render(header: List<String> = emptyList()): String =
        buildString {
            appendLine("# Open-Car-Diag raw adapter log")
            header.forEach { appendLine("# $it") }
            appendLine("# [ms since start] > sent command | < answer line | ! timing event | # note")
            appendLine("# VIN answers are masked; only the manufacturer prefix (WMI) is kept.")
            pinned.forEach { appendEntry(it) }
            if (dropped > 0) appendLine("# … $dropped older entries dropped …")
            ring.forEach { appendEntry(it) }
        }

    private fun StringBuilder.appendEntry(entry: Entry) {
        val stamp = "[${entry.atMs - startMs}]"
        entry.text.lines().forEach { appendLine("$stamp $it") }
    }

    private fun add(entry: Entry) {
        if (!connected && pinned.size < pinnedCapacity) {
            pinned += entry
            return
        }
        ring.addLast(entry)
        while (ring.size > ringCapacity) {
            ring.removeFirst()
            dropped++
        }
    }

    companion object {
        const val DEFAULT_RING_CAPACITY = 2_000
        const val DEFAULT_PINNED_CAPACITY = 2_000

        private val MAKER_SERVICES = setOf("1A", "21", "22")

        /** Mode 09 PID 02 answer header, without spaces. */
        private const val VIN_ANSWER = "4902"
        private const val WMI_LENGTH = 3
        private const val PRINTABLE_FIRST = 0x20
        private const val PRINTABLE_LAST = 0x7E

        /** [title] then one `<` line per raw line, with the VIN answer replaced. */
        private fun answer(
            title: String,
            command: String,
            raw: String,
        ): String {
            val lines = raw.split('\r', '\n').filter { it.isNotBlank() }
            val shown =
                when {
                    // By command, and by content too: after a failed resync a late VIN answer can arrive under the
                    // next command. Masking a harmless line by mistake is fine.
                    isVin(compact(command), lines) -> listOf(maskedVin(lines))

                    lines.isEmpty() -> listOf("(nothing)")

                    else -> lines.map(::escape)
                }
            return (listOf(title) + shown.map { "< $it" }).joinToString("\n")
        }

        private fun compact(text: String) = text.replace(" ", "").uppercase()

        private fun isVin(
            command: String,
            lines: List<String>,
        ): Boolean =
            command in VinMask.COMMANDS ||
                lines.any { VIN_ANSWER in compact(it) } ||
                // Manufacturer blocks may hold the VIN anywhere.
                (command.take(2) in MAKER_SERVICES && VinMask.find(lines) != null)

        private fun maskedVin(lines: List<String>): String {
            val vin = ObdDecoder.decodeVin(ObdFrames.payloads(lines)) ?: VinMask.find(lines)
            val wmi = vin?.take(WMI_LENGTH)
            return if (wmi == null) "[VIN answer hidden]" else "[VIN hidden; WMI $wmi]"
        }

        /** Keeps the file plain ASCII: anything unprintable becomes `\xNN`. */
        private fun escape(line: String): String =
            buildString {
                for (c in line) {
                    if (c.code in PRINTABLE_FIRST..PRINTABLE_LAST) append(c) else append(fmt("\\x%02X", c.code))
                }
            }
    }
}
