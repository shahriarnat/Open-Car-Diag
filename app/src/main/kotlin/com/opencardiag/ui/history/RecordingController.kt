package com.opencardiag.ui.history

import com.opencardiag.core.obd.obd.PidDefinition
import com.opencardiag.data.RecordingStore
import com.opencardiag.data.RecordingTable
import com.opencardiag.ui.UserMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.IOException

data class RecordingUiState(
    val isRecording: Boolean = false,
    /** The live page is closed: nothing is read, so nothing is recorded. */
    val isPaused: Boolean = false,
    val rows: Int = 0,
)

/** What a recording needs from the screen that owns it. */
interface RecordingHost {
    fun updateRecording(change: (RecordingUiState) -> RecordingUiState)

    /** The recording has ended; [message] tells how. */
    fun onRecordingEnded(message: UserMessage)
}

/**
 * Writes the live values to a file while they are polled.
 *
 * @param externalScope application-lifetime scope: the last rows are written even when the screen is closed meanwhile.
 */
class RecordingController(
    private val externalScope: CoroutineScope,
    private val store: RecordingStore,
    private val host: RecordingHost,
    private val clock: () -> Long,
    private val wallClock: () -> Long,
) {
    private class Session(
        val table: RecordingTable,
        val startedAt: Long,
    ) {
        /** Written in order by one coroutine; closing it ends the file. */
        val chunks = Channel<String>(Channel.UNLIMITED)
        val buffer = StringBuilder()
        var rows = 0
    }

    /** Also read by the coroutine that writes the file. */
    @Volatile
    private var session: Session? = null

    val isRecording: Boolean get() = session != null

    /** @param columns fixed for the whole file, also when the dashboard is edited meanwhile. */
    fun start(columns: List<PidDefinition>) {
        if (session != null || columns.isEmpty()) return
        val started = Session(RecordingTable(columns), clock())
        session = started
        host.updateRecording { RecordingUiState(isRecording = true) }
        val at = wallClock()
        externalScope.launch {
            val message =
                try {
                    val name = store.create(at, started.table.header())
                    for (chunk in started.chunks) store.append(name, chunk)
                    UserMessage.RECORDING_SAVED
                } catch (e: IOException) {
                    UserMessage.SAVE_FAILED
                }
            // After a failed write the session is still open; a normal end has already closed it.
            end(started)
            host.onRecordingEnded(message)
        }
    }

    /** One round of readings, by value key. Values the car didn't give are missing. */
    fun add(values: Map<String, Double>) {
        val current = session ?: return
        if (values.isEmpty()) return
        current.buffer.append(current.table.row(wallClock(), clock() - current.startedAt, values))
        current.rows++
        if (current.rows % ROWS_PER_WRITE == 0) flush(current)
        host.updateRecording { it.copy(rows = current.rows) }
        if (current.rows >= MAX_ROWS) stop()
    }

    fun setPaused(paused: Boolean) {
        if (session != null) host.updateRecording { it.copy(isPaused = paused) }
    }

    fun stop() {
        val current = session ?: return
        flush(current)
        end(current)
    }

    private fun end(ended: Session) {
        ended.chunks.close()
        if (session !== ended) return
        session = null
        host.updateRecording { RecordingUiState() }
    }

    private fun flush(current: Session) {
        if (current.buffer.isEmpty()) return
        current.chunks.trySend(current.buffer.toString())
        current.buffer.clear()
    }

    private companion object {
        /** Little is lost if the phone switches off, without writing to the file several times a second. */
        const val ROWS_PER_WRITE = 10

        /** About a day on a slow car, half a day on a fast one: a forgotten recording must not fill the phone. */
        const val MAX_ROWS = 100_000
    }
}
