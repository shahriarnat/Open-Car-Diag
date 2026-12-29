package com.opencardiag.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The kind of car an entry belongs to. Deliberately without the VIN: cars of the same model and equipment share one
 * [id], and the phone keeps no list of particular cars.
 */
@Serializable
data class HistoryCar(
    val id: String,
    /** Catalog ids, if the user picked the car. */
    val brandId: String? = null,
    val modelId: String? = null,
    val isDemo: Boolean = false,
)

@Serializable
enum class CodeEvent { READ, CLEARED }

/**
 * Trouble codes at one time, or for as long as nothing changed: from [firstAt] to [lastAt], read [times] times.
 *
 * @param pending null when they couldn't be read, which is not the same as none.
 * @param permanent null when the car doesn't have them or they couldn't be read.
 */
@Serializable
data class CodeCheck(
    val car: HistoryCar,
    val firstAt: Long,
    val lastAt: Long = firstAt,
    val times: Int = 1,
    val event: CodeEvent = CodeEvent.READ,
    val milOn: Boolean? = null,
    val stored: List<String> = emptyList(),
    val pending: List<String>? = emptyList(),
    val permanent: List<String>? = null,
    /** The car should have told its permanent codes, but didn't. */
    val permanentFailed: Boolean = false,
)

/** @param startedAt also identifies the trip: it is saved again and again while it goes on. */
@Serializable
data class SavedTrip(
    val car: HistoryCar,
    val startedAt: Long,
    val endedAt: Long,
    val km: Double,
    val litres: Double,
) {
    /** Null for a trip that used no fuel at all: there is nothing to divide by. */
    val kmPerLitre: Double? get() = if (litres > 0) km / litres else null
}

/** What the app remembers about earlier connections, newest first. */
@Serializable
data class History(
    val format: Int = FORMAT,
    val checks: List<CodeCheck> = emptyList(),
    val trips: List<SavedTrip> = emptyList(),
) {
    /** A check that found the same as the one before only extends that entry. */
    fun withCheck(check: CodeCheck): History {
        val last = checks.firstOrNull { it.car.id == check.car.id }
        if (last == null || !last.isSameAs(check)) return copy(checks = (listOf(check) + checks).take(MAX_ENTRIES))
        val extended =
            last.copy(
                lastAt = check.lastAt,
                times = last.times + 1,
                milOn = check.milOn ?: last.milOn,
                permanent = check.permanent ?: last.permanent,
                permanentFailed = check.permanentFailed,
            )
        return copy(checks = listOf(extended) + (checks - last))
    }

    /** Adds the trip, or replaces its earlier state. */
    fun withTrip(trip: SavedTrip): History =
        copy(trips = (listOf(trip) + trips.filterNot { it.startedAt == trip.startedAt }).take(MAX_ENTRIES))

    fun withoutTrip(startedAt: Long): History = copy(trips = trips.filterNot { it.startedAt == startedAt })

    /** A full scan doesn't tell the lamp, and older cars have no permanent codes: unknown there matches anything. */
    private fun CodeCheck.isSameAs(other: CodeCheck): Boolean =
        event == CodeEvent.READ &&
            other.event == CodeEvent.READ &&
            stored.toSet() == other.stored.toSet() &&
            pending?.toSet() == other.pending?.toSet() &&
            (permanent == null || other.permanent == null || permanent.toSet() == other.permanent.toSet()) &&
            (milOn == null || other.milOn == null || milOn == other.milOn)

    companion object {
        /** Raise when an old version would misread a new file. */
        const val FORMAT = 1
        const val MAX_ENTRIES = 300

        private val json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            }

        fun encode(history: History): String = json.encodeToString(serializer(), history)

        /** Null when [text] is damaged or comes from a newer version. */
        fun decode(text: String): History? =
            try {
                json.decodeFromString(serializer(), text).takeIf { it.format <= FORMAT }
            } catch (ignored: IllegalArgumentException) {
                null
            }
    }
}
