package com.opencardiag.data

import android.content.Context
import androidx.core.content.FileProvider
import com.opencardiag.core.obd.capture.VehicleCapture
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One saved vehicle scan. [name] is the file name; it says nothing about the car. */
data class SavedCapture(
    val name: String,
    val savedAtMillis: Long,
    val sizeBytes: Long,
)

/** Keeps vehicle scans on the phone until the user shares or deletes them. */
interface CaptureStore {
    /** Newest first. */
    suspend fun list(): List<SavedCapture>

    /** @throws IOException when the file can't be written. */
    suspend fun save(
        capture: VehicleCapture,
        atMillis: Long,
    ): SavedCapture

    /** Null when the file is gone or can't be read. */
    suspend fun load(name: String): VehicleCapture?

    suspend fun delete(name: String)

    /** A content URI string for the share sheet. */
    suspend fun uri(name: String): String
}

/** JSON files in [dir]. [toUri] makes one readable by the app the user shares it with. */
class FileCaptureStore(
    private val dir: File,
    private val ioDispatcher: CoroutineDispatcher,
    private val toUri: (File) -> String,
) : CaptureStore {
    override suspend fun list(): List<SavedCapture> =
        withContext(ioDispatcher) {
            dir
                .listFiles { file -> file.name.endsWith(EXTENSION) }
                .orEmpty()
                .map { SavedCapture(it.name, it.lastModified(), it.length()) }
                .sortedByDescending { it.name }
        }

    override suspend fun save(
        capture: VehicleCapture,
        atMillis: Long,
    ): SavedCapture =
        withContext(ioDispatcher) {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create ${dir.name}")
            val file = File(dir, "scan-${STAMP.format(Instant.ofEpochMilli(atMillis))}$EXTENSION")
            // Written aside first: a full disk must not leave half a file in the list.
            val draft = File(dir, "${file.name}.tmp")
            draft.writeText(capture.toJson(), Charsets.UTF_8)
            if (!draft.renameTo(file)) throw IOException("cannot create ${file.name}")
            SavedCapture(file.name, file.lastModified(), file.length())
        }

    override suspend fun load(name: String): VehicleCapture? =
        withContext(ioDispatcher) {
            try {
                VehicleCapture.fromJson(File(dir, name).readText(Charsets.UTF_8))
            } catch (e: IOException) {
                null
            }
        }

    override suspend fun delete(name: String) {
        withContext(ioDispatcher) { File(dir, name).delete() }
    }

    override suspend fun uri(name: String): String = withContext(ioDispatcher) { toUri(File(dir, name)) }

    companion object {
        private const val EXTENSION = ".json"
        private const val DIR = "captures"

        /** UTC and Latin digits, whatever the phone's language: file names sort by age. */
        private val STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT).withZone(ZoneOffset.UTC)

        /** In the app's own files, not the cache, which the system may clear. */
        fun create(
            context: Context,
            ioDispatcher: CoroutineDispatcher,
        ): FileCaptureStore =
            FileCaptureStore(File(context.filesDir, DIR), ioDispatcher) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it).toString()
            }
    }
}
