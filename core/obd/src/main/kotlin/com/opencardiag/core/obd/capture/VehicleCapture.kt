package com.opencardiag.core.obd.capture

import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.elm.ElmResponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where a capture came from. Names neither the adapter nor its address. */
@Serializable
data class CaptureInfo(
    val app: String,
    /** ISO 8601, UTC. */
    val createdAt: String,
    /** `bluetooth`, `wifi` or `demo`. */
    val source: String,
    /** The car the user picked, if any: catalog ids, not free text. */
    val brand: String? = null,
    val model: String? = null,
    val year: String? = null,
    val ecuProfile: String? = null,
)

/** An ECU that answered, and the `ATSH` header that addresses only this ECU (null when the protocol has none). */
@Serializable
data class EcuAddress(val id: String, val requestHeader: String? = null)

@Serializable
enum class ExchangeStatus { OK, NO_DATA, UNKNOWN_COMMAND, ERROR, TIMEOUT }

/** One request and its raw answer. */
@Serializable
data class CapturedExchange(
    val step: ScanStep,
    val command: String,
    val status: ExchangeStatus,
    val lines: List<String> = emptyList(),
    /** Includes waiting for other requests on the same link, such as live data. */
    val ms: Long = 0,
    /** The temporary `ATSH` header; null = the one the link was opened with. */
    val header: String? = null,
    /** Kind of adapter error, for [ExchangeStatus.ERROR]. */
    val error: String? = null,
)

/**
 * Everything one car answered during a full scan, as raw text. Decoded values are deliberately not stored: they are
 * recomputed by [summarize], so a file recorded today gains from every decoder added later.
 */
@Serializable
data class VehicleCapture(
    val format: Int = FORMAT,
    val info: CaptureInfo,
    val protocol: ElmProtocol,
    /** The `ATSH` header of the whole link; null = the adapter's default. */
    val header: String? = null,
    val ecus: List<EcuAddress> = emptyList(),
    /** The last characters are masked, see [VinMask]. */
    val vin: String? = null,
    /** False when the scan was cancelled or the link was lost. */
    val complete: Boolean,
    val exchanges: List<CapturedExchange>,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        /** Raise when an old reader would misread a new file. */
        const val FORMAT = 1

        private val json =
            Json {
                prettyPrint = true
                encodeDefaults = false
                ignoreUnknownKeys = true
            }

        /** Null when [text] is not a capture, or comes from a newer format. */
        fun fromJson(text: String): VehicleCapture? =
            try {
                json.decodeFromString(serializer(), text).takeIf { it.format <= FORMAT }
            } catch (ignored: IllegalArgumentException) {
                null
            }
    }
}

internal val ElmResponse.status: ExchangeStatus
    get() =
        when (this) {
            is ElmResponse.Ok -> ExchangeStatus.OK
            ElmResponse.NoData -> ExchangeStatus.NO_DATA
            ElmResponse.UnknownCommand -> ExchangeStatus.UNKNOWN_COMMAND
            is ElmResponse.Error -> ExchangeStatus.ERROR
            ElmResponse.Timeout -> ExchangeStatus.TIMEOUT
        }
