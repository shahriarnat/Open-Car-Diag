package com.opencardiag.core.obd.capture

import com.opencardiag.core.obd.obd.ObdFrames
import com.opencardiag.core.obd.obd.fmt
import com.opencardiag.core.obd.obd.u

/**
 * Hides the part of a VIN that identifies one particular car. The first [KEPT] characters (maker, model, year, plant)
 * stay, because they say which cars a capture applies to; the serial number after them becomes `*`.
 */
object VinMask {
    const val KEPT = 11

    /** Requests answered with the VIN: SAE J1979, KWP2000 and UDS. */
    val COMMANDS = setOf("0902", "1A90", "22F190")

    private const val VIN_LENGTH = 17
    private const val MASK = '*'
    private const val HEADER_BYTES = 3

    /** What ECUs without a VIN answer with. Says nothing about the car, so it may stay readable. */
    private val filler = setOf(0x00, 0xFF, ' '.code, '-'.code)

    private val multiFrameLine = Regex("^([0-9A-F]:)\\s*(.*)$")

    /** VINs never use I, O and Q. */
    private val vinCharacters = (('0'..'9') + ('A'..'Z') - setOf('I', 'O', 'Q')).map { it.code }.toSet()

    /** One answer line; [bytes] is empty for a line that isn't hex data (a length line, text). */
    private class Line(val raw: String, val prefix: String, val bytes: MutableList<Int>)

    /** The data bytes of an answer in reading order, and where each one is. */
    private class Answer(val lines: List<Line>) {
        /** K-Line: every line repeats `49 02 <sequence>` before its few data bytes. */
        val hasRepeatedHeaders: Boolean =
            lines.filter { it.bytes.isNotEmpty() && it.prefix.isEmpty() }.let { data ->
                data.size > 1 && data.map { it.bytes.take(2) }.distinct().size == 1
            }

        private val positions: List<Pair<Line, Int>> =
            lines.flatMap { line ->
                line.bytes.indices
                    .drop(if (hasRepeatedHeaders) HEADER_BYTES else 0)
                    .map { line to it }
            }

        val bytes: List<Int> = positions.map { (line, index) -> line.bytes[index] }

        fun hide(hidden: Set<Int>): List<String> {
            hidden.forEach { i -> positions[i].let { (line, index) -> line.bytes[index] = MASK.code } }
            return lines.map { line ->
                if (line.bytes.isEmpty()) line.raw else line.prefix + line.bytes.joinToString(" ") { fmt("%02X", it) }
            }
        }
    }

    fun mask(vin: String): String = vin.take(KEPT).padEnd(vin.length, MASK)

    /** The VIN carried by an answer, if it holds 17 VIN characters in a row. */
    fun find(lines: List<String>): String? {
        val bytes = parse(lines).bytes
        val start = vinStart(bytes) ?: return null
        return bytes.subList(start, start + VIN_LENGTH).map { it.toChar() }.joinToString("")
    }

    /**
     * [lines] with the serial number of any VIN hidden.
     *
     * @param vin the car's VIN when already known; its serial number is hidden wherever it appears.
     * @param isVinAnswer the request asked for the VIN: when none is recognised, all of its data but filler is hidden.
     */
    fun mask(
        lines: List<String>,
        vin: String? = null,
        isVinAnswer: Boolean = false,
    ): List<String> {
        val answer = parse(lines)
        val bytes = answer.bytes
        val start = vinStart(bytes)
        val hidden =
            when {
                // The run may be longer than a VIN and the VIN start later in it, so hide to its end.
                start != null -> {
                    (start + KEPT until runEnd(bytes, start)).toSet()
                }

                // Replayed from a capture: already masked.
                bytes.windowed(VIN_LENGTH - KEPT).any { run -> run.all { it == MASK.code } } -> {
                    emptySet()
                }

                isVinAnswer -> {
                    val data = (if (answer.hasRepeatedHeaders) 0 else HEADER_BYTES) until bytes.size
                    data.filter { bytes[it] !in filler }.toSet()
                }

                else -> {
                    emptySet()
                }
            } + serialPositions(bytes, vin)
        return if (hidden.isEmpty()) lines else answer.hide(hidden)
    }

    /** [lines] with only the serial number of [vin] hidden, for answers whose long texts are not VINs. */
    fun maskSerial(
        lines: List<String>,
        vin: String?,
    ): List<String> {
        val answer = parse(lines)
        val hidden = serialPositions(answer.bytes, vin)
        return if (hidden.isEmpty()) lines else answer.hide(hidden)
    }

    private fun parse(lines: List<String>): Answer =
        Answer(
            lines.map { line ->
                val match = multiFrameLine.matchEntire(line.trim())
                val prefix = match?.let { "${it.groupValues[1]} " }.orEmpty()
                val bytes = ObdFrames.hexToBytes(match?.groupValues?.get(2) ?: line)
                Line(line, prefix, bytes?.map { it.u() }.orEmpty().toMutableList())
            },
        )

    private fun vinStart(bytes: List<Int>): Int? =
        bytes.indices.firstOrNull { start -> runEnd(bytes, start) - start >= VIN_LENGTH }

    private fun runEnd(
        bytes: List<Int>,
        start: Int,
    ): Int {
        var end = start
        while (end < bytes.size && bytes[end] in vinCharacters) end++
        return end
    }

    private fun serialPositions(
        bytes: List<Int>,
        vin: String?,
    ): Set<Int> {
        val serial = vin?.drop(KEPT)?.map { it.code }?.takeIf { it.isNotEmpty() } ?: return emptySet()
        return bytes
            .windowed(serial.size)
            .withIndex()
            .filter { it.value == serial }
            .flatMap { (start, _) -> start until start + serial.size }
            .toSet()
    }
}
