package com.opencardiag.ui.history

import com.opencardiag.core.obd.capture.CaptureSummary
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.data.CodeCheck
import com.opencardiag.data.CodeEvent
import com.opencardiag.data.History
import com.opencardiag.data.HistoryCar
import com.opencardiag.data.HistoryStore
import com.opencardiag.data.RecordingStore
import com.opencardiag.data.SavedRecording
import com.opencardiag.data.SavedTrip
import com.opencardiag.ui.DtcUiState
import com.opencardiag.ui.UserMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.io.IOException

/** What the user is asked to confirm before it is deleted for good. */
sealed interface HistoryItem {
    data object AllChecks : HistoryItem

    data class Trip(
        val startedAt: Long,
    ) : HistoryItem

    data class Recording(
        val name: String,
    ) : HistoryItem
}

data class HistoryUiState(
    val checks: List<CodeCheck> = emptyList(),
    val trips: List<SavedTrip> = emptyList(),
    val recordings: List<SavedRecording> = emptyList(),
    val confirmDelete: HistoryItem? = null,
) {
    val isEmpty: Boolean get() = checks.isEmpty() && trips.isEmpty() && recordings.isEmpty()
}

sealed interface HistoryEvent {
    data class ShareRecording(
        val name: String,
    ) : HistoryEvent

    data class RequestDelete(
        val item: HistoryItem,
    ) : HistoryEvent

    data object ConfirmDelete : HistoryEvent

    data object DismissDelete : HistoryEvent
}

/** Everything that outlives a connection: trouble-code history, trips and recordings. */
class HistoryDependencies(
    val history: HistoryStore,
    val recordings: RecordingStore,
)

/** What the history needs from the screen that owns it. */
interface HistoryHost {
    fun updateHistory(change: (HistoryUiState) -> HistoryUiState)

    fun showMessage(message: UserMessage)

    /** Opens the share sheet for the URI that [uri] returns. */
    fun shareRecording(uri: suspend () -> String)
}

/**
 * Remembers what was found, and manages it.
 *
 * @param externalScope application-lifetime scope: what was measured is saved even when the screen is closed meanwhile.
 */
class HistoryController(
    private val scope: CoroutineScope,
    private val externalScope: CoroutineScope,
    private val dependencies: HistoryDependencies,
    private val host: HistoryHost,
    private val wallClock: () -> Long,
) {
    private val store get() = dependencies.history
    private var pendingDelete: HistoryItem? = null

    /** The trip still going on is saved again and again; once deleted it must not come back. */
    private val deletedTrips = mutableSetOf<Long>()

    init {
        scope.launch {
            store.history.collect { saved ->
                host.updateHistory { it.copy(checks = saved.checks, trips = saved.trips) }
            }
        }
        scope.launch {
            try {
                store.load()
            } catch (e: IOException) {
                host.showMessage(UserMessage.HISTORY_UNREADABLE)
            }
        }
        refreshRecordings()
    }

    fun onEvent(event: HistoryEvent) {
        when (event) {
            is HistoryEvent.ShareRecording -> host.shareRecording { dependencies.recordings.uri(event.name) }
            is HistoryEvent.RequestDelete -> askDelete(event.item)
            HistoryEvent.ConfirmDelete -> delete()
            HistoryEvent.DismissDelete -> askDelete(null)
        }
    }

    /** Codes just read on the trouble-code page. */
    fun onCodesRead(
        car: HistoryCar?,
        codes: DtcUiState,
    ) = add(car) { now ->
        copy(
            firstAt = now,
            lastAt = now,
            milOn = codes.milOn,
            stored = codes.stored.map { it.value },
            pending = codes.pending.takeUnless { DtcKind.PENDING in codes.unread }?.map { it.value },
            permanent = codes.permanent.takeUnless { DtcKind.PERMANENT in codes.unread }?.map { it.value },
            permanentFailed = DtcKind.PERMANENT in codes.failed,
        )
    }

    /** Codes found by a full scan; nothing when the scan ended before it got to them. */
    fun onScanned(
        car: HistoryCar,
        summary: CaptureSummary,
    ) {
        if (DtcKind.STORED in summary.unread) return
        add(car) {
            copy(
                stored = summary.stored.map { it.value },
                pending =
                    (summary.pending - summary.stored.toSet())
                        .takeUnless { DtcKind.PENDING in summary.unread }
                        ?.map { it.value },
                permanent = summary.permanent.takeUnless { DtcKind.PERMANENT in summary.unread }?.map { it.value },
                permanentFailed = DtcKind.PERMANENT in summary.failed,
            )
        }
    }

    fun onCodesCleared(car: HistoryCar?) = add(car) { copy(event = CodeEvent.CLEARED) }

    fun saveTrip(trip: SavedTrip) {
        if (trip.startedAt !in deletedTrips) update { it.withTrip(trip) }
    }

    /** The trip's figures turned out to be wrong. */
    fun discardTrip(startedAt: Long) = update { it.withoutTrip(startedAt) }

    fun refreshRecordings() {
        scope.launch {
            val saved = dependencies.recordings.list()
            host.updateHistory { it.copy(recordings = saved) }
        }
    }

    private fun add(
        car: HistoryCar?,
        fill: CodeCheck.(now: Long) -> CodeCheck,
    ) {
        if (car == null) return
        val now = wallClock()
        val check = CodeCheck(car, firstAt = now).fill(now)
        update { it.withCheck(check) }
    }

    private fun update(change: (History) -> History) {
        // Undispatched, so that changes reach the store in the order they were made here.
        externalScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                store.update(change)
            } catch (e: IOException) {
                host.showMessage(UserMessage.SAVE_FAILED)
            }
        }
    }

    private fun askDelete(item: HistoryItem?) {
        pendingDelete = item
        host.updateHistory { it.copy(confirmDelete = item) }
    }

    private fun delete() {
        val item = pendingDelete ?: return
        askDelete(null)
        when (item) {
            HistoryItem.AllChecks -> {
                update { it.copy(checks = emptyList()) }
            }

            is HistoryItem.Trip -> {
                deletedTrips += item.startedAt
                discardTrip(item.startedAt)
            }

            is HistoryItem.Recording -> {
                scope.launch {
                    dependencies.recordings.delete(item.name)
                    refreshRecordings()
                }
            }
        }
    }
}
