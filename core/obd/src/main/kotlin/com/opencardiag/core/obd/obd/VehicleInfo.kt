package com.opencardiag.core.obd.obd

/** "What do you support" answers: `<service + 0x40> <base> [extra byte] <4-byte bitmap>`. */
object SupportBitmap {
    private const val BITMAP_BYTES = 4
    private const val STEP = 0x20

    /**
     * The numbers advertised by the answer to `<service> <base>`; bit 7 of the first byte means base + 1. Answers of
     * several ECUs are merged. Modes 05, 06 and 09 may put one more byte (sensor, `FF`, message count) before the
     * bitmap.
     */
    fun decode(
        service: Int,
        base: Int,
        payloads: List<ByteArray>,
    ): Set<Int> {
        val header = listOf(service + 0x40, base)
        return payloads
            .map { payload -> payload.map { it.u() } }
            .filter { it.size >= 2 + BITMAP_BYTES && it.take(2) == header }
            .flatMap { bytes ->
                val bitmap = bytes.drop(if (bytes.size > 2 + BITMAP_BYTES && service != 0x01) 3 else 2)
                (0 until STEP).filter { bit -> bitmap[bit / 8] and (0x80 shr bit % 8) != 0 }.map { base + it + 1 }
            }.toSortedSet()
    }
}

/** One in-use performance counter (mode 09): how often a monitor finished versus how often it could have. */
data class PerformanceRatio(
    val monitor: ReadinessMonitor,
    /** Null for monitors that exist once per engine. */
    val bank: Int?,
    val completions: Int,
    val conditions: Int,
)

/** Mode 09 performance tracking since the counters were last reset (never, on most ECUs). */
data class PerformanceTracking(
    val ignitionCycles: Int,
    val conditionsMet: Int,
    val ratios: List<PerformanceRatio>,
)

/** Decoders for mode 09 (vehicle information). VIN decoding lives in [ObdDecoder]. */
object VehicleInfoDecoder {
    const val VIN = 0x02
    const val CALIBRATION_ID = 0x04
    const val CALIBRATION_NUMBER = 0x06
    const val PERFORMANCE_SPARK = 0x08
    const val ECU_NAME = 0x0A
    const val PERFORMANCE_DIESEL = 0x0B

    private const val RESPONSE = 0x49
    private const val CALIBRATION_ID_LENGTH = 16
    private const val CVN_LENGTH = 4

    /** Software (calibration) identifiers, one or more per ECU. */
    fun calibrationIds(
        payloads: List<ByteArray>,
        isCan: Boolean,
    ): List<String> =
        data(CALIBRATION_ID, payloads, isCan)
            .flatMap { it.chunked(CALIBRATION_ID_LENGTH) }
            .map(::text)
            .filter { it.isNotEmpty() }
            .distinct()

    /** Checksums of the calibrations, as hex: they show whether the ECU software was changed. */
    fun calibrationNumbers(
        payloads: List<ByteArray>,
        isCan: Boolean,
    ): List<String> =
        data(CALIBRATION_NUMBER, payloads, isCan)
            .flatMap { it.chunked(CVN_LENGTH) }
            .filter { it.size == CVN_LENGTH }
            .map { bytes -> bytes.joinToString("") { fmt("%02X", it) } }
            .distinct()

    fun ecuNames(
        payloads: List<ByteArray>,
        isCan: Boolean,
    ): List<String> = data(ECU_NAME, payloads, isCan).map(::text).filter { it.isNotEmpty() }.distinct()

    fun performance(
        infoType: Int,
        payloads: List<ByteArray>,
        isCan: Boolean,
    ): PerformanceTracking? {
        val bytes = data(infoType, payloads, isCan).firstOrNull() ?: return null
        val counters = bytes.chunked(2).filter { it.size == 2 }.map { it[0] * 256 + it[1] }
        if (counters.size < 2) return null
        val monitors = if (infoType == PERFORMANCE_DIESEL) DIESEL_COUNTERS else SPARK_COUNTERS
        val ratios =
            counters.drop(2).chunked(2).zip(monitors).mapNotNull { (pair, monitor) ->
                if (pair.size < 2) null else PerformanceRatio(monitor.first, monitor.second, pair[0], pair[1])
            }
        return PerformanceTracking(ignitionCycles = counters[1], conditionsMet = counters[0], ratios)
    }

    /**
     * The data bytes of each answering ECU. CAN: `49 <type> <count> data…`, already reassembled. K-Line: several
     * lines `49 <type> <sequence> d d d d` that belong together.
     */
    private fun data(
        infoType: Int,
        payloads: List<ByteArray>,
        isCan: Boolean,
    ): List<List<Int>> {
        val own = payloads.filter { it.size > 3 && it[0].u() == RESPONSE && it[1].u() == infoType }
        if (own.isEmpty()) return emptyList()

        fun ByteArray.dataBytes() = drop(3).map { it.u() }
        return if (isCan) own.map { it.dataBytes() } else listOf(own.sortedBy { it[2].u() }.flatMap { it.dataBytes() })
    }

    private fun text(bytes: List<Int>): String =
        bytes
            .map { if (it in 0x20..0x7E) it.toChar() else ' ' }
            .joinToString("")
            .replace(Regex(" +"), " ")
            .trim()

    /** Spark ignition, in message order after the two general counters. */
    private val SPARK_COUNTERS: List<Pair<ReadinessMonitor, Int?>> =
        listOf(
            ReadinessMonitor.CATALYST to 1,
            ReadinessMonitor.CATALYST to 2,
            ReadinessMonitor.OXYGEN_SENSOR to 1,
            ReadinessMonitor.OXYGEN_SENSOR to 2,
            ReadinessMonitor.EGR_VVT to null,
            ReadinessMonitor.SECONDARY_AIR to null,
            ReadinessMonitor.EVAPORATIVE_SYSTEM to null,
        )

    /** Compression ignition; the NOx adsorber slot shares the NOx label. */
    private val DIESEL_COUNTERS: List<Pair<ReadinessMonitor, Int?>> =
        listOf(
            ReadinessMonitor.NMHC_CATALYST to null,
            ReadinessMonitor.NOX_SCR to 1,
            ReadinessMonitor.NOX_SCR to 2,
            ReadinessMonitor.PARTICULATE_FILTER to null,
            ReadinessMonitor.EXHAUST_GAS_SENSOR to null,
            ReadinessMonitor.EGR_VVT to null,
            ReadinessMonitor.BOOST_PRESSURE to null,
            ReadinessMonitor.FUEL_SYSTEM to null,
        )
}

/** Mode 01 PID 51. Alcohol fuels and the many hybrid and bi-fuel variants are grouped. */
enum class FuelType {
    PETROL,
    DIESEL,
    LPG,
    CNG,
    ALCOHOL,
    ELECTRIC,
    BIFUEL,
    HYBRID,
    ;

    companion object {
        fun of(code: Int): FuelType? =
            when (code) {
                0x01 -> PETROL
                0x02, 0x03 -> ALCOHOL
                0x04 -> DIESEL
                0x05, 0x07 -> LPG
                0x06 -> CNG
                0x08 -> ELECTRIC
                in 0x09..0x10, 0x17 -> BIFUEL
                in 0x11..0x16 -> HYBRID
                else -> null
            }

        /** What the engine burns now: bi-fuel cars and hybrids say so in the same code. */
        fun burning(code: Int): FuelType? =
            when (code) {
                0x09 -> PETROL
                0x0A, 0x0B, 0x12 -> ALCOHOL
                0x0C, 0x0E -> LPG
                0x0D -> CNG
                0x13, 0x17 -> DIESEL
                else -> of(code)
            }
    }
}

/** Mode 01 PID 1C: the OBD standard the car was certified to. Names are international, so not translated. */
fun obdStandardName(code: Int): String? =
    mapOf(
        0x01 to "OBD-II (CARB)",
        0x02 to "OBD (EPA)",
        0x03 to "OBD, OBD-II",
        0x04 to "OBD-I",
        0x06 to "EOBD",
        0x07 to "EOBD, OBD-II",
        0x08 to "EOBD, OBD",
        0x09 to "EOBD, OBD, OBD-II",
        0x0A to "JOBD",
        0x0B to "JOBD, OBD-II",
        0x0C to "JOBD, EOBD",
        0x0D to "JOBD, EOBD, OBD-II",
    )[code]

/** Fuel system status (mode 01, PID 03): whether the mixture is corrected from the oxygen sensor (closed loop). */
enum class FuelControl(private val code: Int) {
    /** Not yet warm enough for closed loop. */
    OPEN_COLD(0x01),
    CLOSED(0x02),

    /** Because of engine load, or fuel cut while slowing down. */
    OPEN_DRIVING(0x04),
    OPEN_FAULT(0x08),

    /** Closed loop, but with a fault in at least one oxygen sensor. */
    CLOSED_FAULT(0x10),
    ;

    companion object {
        /** Null for 0 (engine off) and for undefined codes. */
        fun of(code: Int): FuelControl? = entries.firstOrNull { it.code == code }
    }
}
