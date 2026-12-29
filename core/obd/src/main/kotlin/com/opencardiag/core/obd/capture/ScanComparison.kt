package com.opencardiag.core.obd.capture

import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.obd.MonitorTest

/** What became of a trouble code between two scans. */
enum class CodeChange {
    NEW,

    /** Only suspected in the older scan, confirmed in the newer one. */
    CONFIRMED,
    STILL_THERE,
    GONE,

    /** In one scan only, but the other one couldn't read every kind of code: it may have been there too. */
    UNCERTAIN,
}

data class ComparedCode(val code: DtcCode, val change: CodeChange)

/** Why a comparison has to be read with care. */
enum class ComparisonWarning { DIFFERENT_CAR, DIFFERENT_SOFTWARE, DIFFERENT_PROTOCOL, INCOMPLETE, CODES_NOT_READ }

/**
 * Two scans side by side, whichever order they were given in. Live values are left out on purpose: they differ
 * between a cold and a warm engine without anything being wrong.
 */
data class ScanComparison(
    /** ISO 8601, UTC. */
    val olderAt: String,
    val newerAt: String,
    /** Most important first, in the order of [CodeChange]. */
    val codes: List<ComparedCode>,
    /** Self-tests whose verdict changed, as measured in the newer scan. */
    val tests: List<MonitorTest>,
    val warnings: List<ComparisonWarning>,
) {
    companion object {
        fun of(
            first: VehicleCapture,
            second: VehicleCapture,
        ): ScanComparison {
            // ISO timestamps in one time zone sort like the moments they name.
            val (older, newer) = listOf(first, second).sortedBy { it.info.createdAt }
            val before = older.summarize()
            val after = newer.summarize()
            return ScanComparison(
                olderAt = older.info.createdAt,
                newerAt = newer.info.createdAt,
                codes = compareCodes(before, after),
                tests = changedTests(before, after),
                warnings = warnings(older to before, newer to after),
            )
        }

        private fun compareCodes(
            before: CaptureSummary,
            after: CaptureSummary,
        ): List<ComparedCode> =
            (before.allCodes + after.allCodes)
                .distinct()
                .map { ComparedCode(it, change(it, before, after)) }
                .sortedWith(compareBy({ it.change }, { it.code.value }))

        private fun change(
            code: DtcCode,
            before: CaptureSummary,
            after: CaptureSummary,
        ): CodeChange =
            when {
                code !in before.allCodes -> if (before.excludes(code, after)) CodeChange.NEW else CodeChange.UNCERTAIN
                code !in after.allCodes -> if (after.excludes(code, before)) CodeChange.GONE else CodeChange.UNCERTAIN
                before.isOnlyPending(code) && !after.isOnlyPending(code) -> CodeChange.CONFIRMED
                else -> CodeChange.STILL_THERE
            }

        private val CaptureSummary.allCodes: List<DtcCode> get() = stored + pending + permanent

        /** Cars without permanent codes don't answer that request; the other two kinds must have been read. */
        private val CaptureSummary.isSure: Boolean get() = DtcKind.STORED !in unread && DtcKind.PENDING !in unread

        /**
         * True when a scan without [code] proves that it wasn't there. A code the [other] scan has as permanent only
         * counts as absent if the permanent codes were read here too.
         */
        private fun CaptureSummary.excludes(
            code: DtcCode,
            other: CaptureSummary,
        ) = isSure && (code !in other.permanent || DtcKind.PERMANENT !in unread)

        private fun CaptureSummary.isOnlyPending(code: DtcCode) = code !in stored && code !in permanent

        private fun changedTests(
            before: CaptureSummary,
            after: CaptureSummary,
        ): List<MonitorTest> {
            fun MonitorTest.id() = Triple(subject, position, testId)
            val old = before.tests.associateBy { it.id() }
            return after.tests.filter { test -> old[test.id()]?.let { it.passed != test.passed } == true }
        }

        private fun warnings(
            older: Pair<VehicleCapture, CaptureSummary>,
            newer: Pair<VehicleCapture, CaptureSummary>,
        ): List<ComparisonWarning> {
            val captures = listOf(older.first, newer.first)
            val vins = captures.mapNotNull { it.vin }.distinct()
            val software = listOf(older.second, newer.second).map { it.calibrationIds }.filter { it.isNotEmpty() }
            return buildList {
                if (vins.size > 1) add(ComparisonWarning.DIFFERENT_CAR)
                if (software.distinct().size > 1) add(ComparisonWarning.DIFFERENT_SOFTWARE)
                if (captures.distinctBy { it.protocol }.size > 1) add(ComparisonWarning.DIFFERENT_PROTOCOL)
                if (captures.any { !it.complete }) add(ComparisonWarning.INCOMPLETE)
                if (!older.second.isSure || !newer.second.isSure) add(ComparisonWarning.CODES_NOT_READ)
            }
        }
    }
}
