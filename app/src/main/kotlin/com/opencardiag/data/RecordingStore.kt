package com.opencardiag.data

import android.content.Context
import androidx.core.content.FileProvider
import com.opencardiag.core.obd.obd.PidDefinition
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One saved recording of live values. */
data class SavedRecording(
    val name: String,
    val savedAtMillis: Long,
    val sizeBytes: Long,
)

/** Keeps recordings of live values on the phone until the user deletes them. */
interface RecordingStore {
    /** Newest first. */
    suspend fun list(): List<SavedRecording>

    /**
     * Starts a file with [text] and returns its name.
     *
     * @throws IOException when it can't be written.
     */
    suspend fun create(
        atMillis: Long,
        text: String,
    ): String

    /** @throws IOException when the file can't be written. */
    suspend fun append(
        name: String,
        text: String,
    )

    suspend fun delete(name: String)

    /** A content URI string for the share sheet. */
    suspend fun uri(name: String): String
}

/**
 * The table a recording is made of: one row per round of readings, one column per value. Names, decimal points and
 * digits are the same in every language, so any spreadsheet or script can read the file.
 */
class RecordingTable(
    private val columns: List<PidDefinition>,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    /** Starts with a byte order mark: without it Excel misreads the degree sign. */
    fun header(): String =
        BYTE_ORDER_MARK + (listOf("time", "seconds") + columns.map { "${it.key} [${it.unit}]" }).toLine()

    /** A value the car didn't give leaves its cell empty, never an old value. */
    fun row(
        atMillis: Long,
        elapsedMillis: Long,
        values: Map<String, Double>,
    ): String {
        val time = TIME.withZone(zone).format(Instant.ofEpochMilli(atMillis))
        val seconds = String.format(Locale.ROOT, "%.2f", elapsedMillis / MILLIS_PER_SECOND)
        return (listOf(time, seconds) + columns.map { values[it.key]?.let(::number).orEmpty() }).toLine()
    }

    private fun number(value: Double) = String.format(Locale.ROOT, "%.3f", value).trimEnd('0').trimEnd('.')

    private fun List<String>.toLine() = joinToString(",", postfix = "\r\n")

    private companion object {
        const val BYTE_ORDER_MARK = "\uFEFF"
        const val MILLIS_PER_SECOND = 1000.0
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
    }
}

/** CSV files in [dir]. [toUri] makes one readable by the app the user shares it with. */
class FileRecordingStore(
    private val dir: File,
    private val ioDispatcher: CoroutineDispatcher,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val toUri: (File) -> String,
) : RecordingStore {
    override suspend fun list(): List<SavedRecording> =
        withContext(ioDispatcher) {
            dir
                .listFiles { file -> file.name.endsWith(EXTENSION) }
                .orEmpty()
                .map { SavedRecording(it.name, it.lastModified(), it.length()) }
                .sortedByDescending { it.savedAtMillis }
        }

    override suspend fun create(
        atMillis: Long,
        text: String,
    ): String =
        withContext(ioDispatcher) {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create ${dir.name}")
            val name = "recording-${STAMP.withZone(zone).format(Instant.ofEpochMilli(atMillis))}$EXTENSION"
            File(dir, name).writeText(text)
            name
        }

    override suspend fun append(
        name: String,
        text: String,
    ) = withContext(ioDispatcher) { File(dir, name).appendText(text) }

    override suspend fun delete(name: String) {
        withContext(ioDispatcher) { File(dir, name).delete() }
    }

    override suspend fun uri(name: String): String = withContext(ioDispatcher) { toUri(File(dir, name)) }

    companion object {
        private const val EXTENSION = ".csv"

        /** Also named in `res/xml/file_paths.xml`; sharing fails without it. */
        private const val DIR = "recordings"

        /** Latin digits whatever the phone's language. */
        private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

        fun create(
            context: Context,
            ioDispatcher: CoroutineDispatcher,
        ): FileRecordingStore =
            FileRecordingStore(File(context.filesDir, DIR), ioDispatcher) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it).toString()
            }
    }
}
