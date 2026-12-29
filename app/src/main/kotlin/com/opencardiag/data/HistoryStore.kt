package com.opencardiag.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

interface HistoryStore {
    /** Empty until [load] or [update] has read the file. */
    val history: StateFlow<History>

    /** @throws IOException when the file can't be read. */
    suspend fun load()

    /** @throws IOException when the file can't be read or written; nothing changes then. */
    suspend fun update(change: (History) -> History)
}

/**
 * One JSON file, replaced in a single rename, so a crash never leaves half a file. There must be a single instance per
 * file (the application holds it).
 */
class FileHistoryStore(
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher,
) : HistoryStore {
    private val mutex = Mutex()
    private val state = MutableStateFlow(History())
    private var loaded = false

    override val history: StateFlow<History> = state.asStateFlow()

    override suspend fun load() = mutex.withLock { loadLocked() }

    /** A file this version can't read is kept aside, not overwritten. */
    private suspend fun loadLocked() {
        if (loaded) return
        state.value =
            withContext(ioDispatcher) {
                if (!file.exists()) return@withContext History()
                History.decode(file.readText())
                    ?: History().also { file.copyTo(File(file.path + ".damaged"), overwrite = true) }
            }
        loaded = true
    }

    override suspend fun update(change: (History) -> History) =
        mutex.withLock {
            loadLocked()
            val after = change(state.value)
            if (after == state.value) return@withLock
            withContext(ioDispatcher) { write(after) }
            state.value = after
        }

    private fun write(history: History) {
        file.parentFile?.let { if (!it.isDirectory && !it.mkdirs()) throw IOException("cannot create ${it.name}") }
        val temp = File(file.path + ".tmp")
        temp.writeText(History.encode(history))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
