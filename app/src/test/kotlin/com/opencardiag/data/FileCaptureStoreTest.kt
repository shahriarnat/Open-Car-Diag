package com.opencardiag.data

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.capture.CaptureInfo
import com.opencardiag.core.obd.capture.VehicleCapture
import com.opencardiag.core.obd.elm.ElmProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Locale

class FileCaptureStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dir by lazy { File(folder.root, "captures") }
    private val store by lazy { FileCaptureStore(dir, Dispatchers.Unconfined) { "content://${it.name}" } }
    private val capture =
        VehicleCapture(
            info = CaptureInfo(app = "1.0", createdAt = "2026-01-01T00:00:00Z", source = "wifi"),
            protocol = ElmProtocol.ISO_9141_2,
            complete = true,
            exchanges = emptyList(),
        )

    @Test
    fun `saves, lists newest first, loads and deletes`() =
        runTest {
            assertThat(store.list()).isEmpty()
            val older = store.save(capture, 1_765_000_000_000)
            val newer = store.save(capture.copy(complete = false), 1_765_000_060_000)

            assertThat(store.list().map { it.name }).containsExactly(newer.name, older.name).inOrder()
            assertThat(store.load(newer.name)?.complete).isFalse()
            assertThat(store.uri(older.name)).isEqualTo("content://${older.name}")

            store.delete(older.name)
            assertThat(store.load(older.name)).isNull()
            assertThat(dir.list()).asList().containsExactly(newer.name)
        }

    /** Regression guard: a Persian phone would otherwise write Persian digits into the file name. */
    @Test
    fun `file names use Latin digits in every language`() =
        runTest {
            val before = Locale.getDefault()
            try {
                Locale.setDefault(Locale.forLanguageTag("fa-IR"))
                assertThat(store.save(capture, 1_765_000_000_000).name).isEqualTo("scan-20251206-054640.json")
            } finally {
                Locale.setDefault(before)
            }
        }

    @Test
    fun `a file that isn't a scan is not loaded, and a blocked folder is an IOException`() {
        runTest {
            dir.mkdirs()
            File(dir, "broken.json").writeText("{ not a scan")
            assertThat(store.load("broken.json")).isNull()
        }
        val blocked = FileCaptureStore(folder.newFile("file"), Dispatchers.Unconfined) { it.name }
        assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { blocked.save(capture, 0) } }
    }
}
