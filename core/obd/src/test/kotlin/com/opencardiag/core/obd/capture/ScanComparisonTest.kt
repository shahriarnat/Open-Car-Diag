package com.opencardiag.core.obd.capture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcKind
import org.junit.Test

class ScanComparisonTest {
    /** `04 20` is P0420, `01 33` is P0133. Null = the request timed out. */
    private fun scan(
        day: Int,
        stored: String? = "43 00 00 00 00 00 00",
        pending: String? = "47 00 00 00 00 00 00",
        complete: Boolean = true,
        vin: String? = null,
        extra: List<CapturedExchange> = emptyList(),
    ) = VehicleCapture(
        info = CaptureInfo(app = "1", createdAt = "2026-01-0${day}T10:00:00Z", source = "wifi"),
        protocol = ElmProtocol.ISO_9141_2,
        vin = vin,
        complete = complete,
        exchanges = listOf(answer("03", stored), answer("07", pending)) + extra,
    )

    private fun answer(
        command: String,
        line: String?,
    ) = CapturedExchange(
        step = ScanStep.CODES,
        command = command,
        status = if (line == null) ExchangeStatus.TIMEOUT else ExchangeStatus.OK,
        lines = listOfNotNull(line),
    )

    private fun change(
        older: VehicleCapture,
        newer: VehicleCapture,
    ) = ScanComparison
        .of(older, newer)
        .codes
        .singleOrNull()
        ?.change

    private val withStored = "43 04 20 00 00 00 00"
    private val withPending = "47 04 20 00 00 00 00"

    @Test
    fun `every way a code can change`() {
        val none = scan(1)
        val cases =
            listOf(
                Triple(none, scan(2, stored = withStored), CodeChange.NEW),
                Triple(none, scan(2, pending = withPending), CodeChange.NEW),
                Triple(scan(1, stored = withStored), scan(2), CodeChange.GONE),
                Triple(scan(1, pending = withPending), scan(2, stored = withStored), CodeChange.CONFIRMED),
                Triple(scan(1, pending = withPending), scan(2, pending = withPending), CodeChange.STILL_THERE),
                Triple(scan(1, stored = withStored), scan(2, pending = withPending), CodeChange.STILL_THERE),
                Triple(none, scan(2), null),
            )
        for ((older, newer, expected) in cases) {
            assertWithMessage("$expected").that(change(older, newer)).isEqualTo(expected)
        }
    }

    /** A lost answer must never read as "the fault is gone". */
    @Test
    fun `a kind of code that wasn't read proves nothing`() {
        assertThat(scan(1, pending = null).summarize().unread).containsExactly(DtcKind.PENDING, DtcKind.PERMANENT)
        assertThat(change(scan(1, pending = withPending), scan(2, pending = null))).isEqualTo(CodeChange.UNCERTAIN)
        assertThat(change(scan(1, stored = null), scan(2, stored = withStored))).isEqualTo(CodeChange.UNCERTAIN)
        val stopped = scan(2, complete = false).copy(exchanges = emptyList())
        val comparison = ScanComparison.of(scan(1, stored = withStored), stopped)
        assertThat(comparison.codes).containsExactly(ComparedCode(DtcCode("P0420"), CodeChange.UNCERTAIN))
        assertThat(comparison.warnings).containsExactly(ComparisonWarning.INCOMPLETE, ComparisonWarning.CODES_NOT_READ)
    }

    @Test
    fun `the date decides which scan is older, not the order they were picked in`() {
        val older = scan(1)
        val newer = scan(2, stored = withStored)

        assertThat(ScanComparison.of(newer, older)).isEqualTo(ScanComparison.of(older, newer))
        assertThat(ScanComparison.of(newer, older).olderAt).isEqualTo("2026-01-01T10:00:00Z")
    }

    @Test
    fun `scans of different cars are marked`() {
        val warnings = ScanComparison.of(scan(1, vin = "NAA1*"), scan(2, vin = "NAA2*")).warnings

        assertThat(warnings).containsExactly(ComparisonWarning.DIFFERENT_CAR)
        assertThat(ScanComparison.of(scan(1), scan(2, vin = "NAA2*")).warnings).isEmpty()
    }

    /** The two real scans of the same Dena, engine off and idling. */
    @Test
    fun `the Dena still has its pending catalyst code`() {
        fun load(name: String) =
            VehicleCapture.fromJson(
                checkNotNull(javaClass.getResource("/captures/ikco-dena-bosch-me749-$name.json")).readText(),
            )!!

        val comparison = ScanComparison.of(load("engine-off"), load("idle"))

        assertThat(comparison.codes).containsExactly(ComparedCode(DtcCode("P0420"), CodeChange.STILL_THERE))
        assertThat(comparison.warnings).isEmpty()
    }

    @Test
    fun `a permanent code is gone only if permanent codes were read again`() {
        val found = scan(1, extra = listOf(answer("0A", "4A 04 20 00 00 00 00")))
        val none = scan(2, extra = listOf(answer("0A", "4A 00 00 00 00 00 00")))
        val lost = scan(2, extra = listOf(answer("0A", null)))
        val lostBefore = scan(1, extra = listOf(answer("0A", null)))
        val foundLater = scan(2, extra = listOf(answer("0A", "4A 04 20 00 00 00 00")))

        assertThat(change(found, none)).isEqualTo(CodeChange.GONE)
        assertThat(change(found, lost)).isEqualTo(CodeChange.UNCERTAIN)
        assertThat(change(lostBefore, foundLater)).isEqualTo(CodeChange.UNCERTAIN)
    }

    /** Only CAN cars have permanent codes, so only there is a missing answer worth telling. */
    @Test
    fun `unread permanent codes count as failed on CAN only`() {
        assertThat(scan(1).summarize().failed).isEmpty()
        assertThat(scan(1).copy(protocol = ElmProtocol.ISO_15765_4_CAN_11BIT_500K).summarize().failed)
            .containsExactly(DtcKind.PERMANENT)
    }
}
