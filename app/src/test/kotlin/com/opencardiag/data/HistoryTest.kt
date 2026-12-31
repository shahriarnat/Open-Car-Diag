package com.opencardiag.data

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.obd.Pids
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset
import java.util.Locale

class HistoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dena = HistoryCar("dena", "ikco", "dena")
    private val rio = HistoryCar("rio")

    private fun check(
        at: Long,
        vararg stored: String,
        car: HistoryCar = dena,
    ) = CodeCheck(car, firstAt = at, stored = stored.toList())

    @Test
    fun `equal checks become one entry, even with another car's in between`() {
        val history =
            History()
                .withCheck(check(1, "P0420"))
                .withCheck(check(2, "P0301", car = rio))
                .withCheck(check(3, "P0420"))

        assertThat(history.checks).hasSize(2)
        assertThat(history.checks.first()).isEqualTo(check(1, "P0420").copy(lastAt = 3, times = 2))
    }

    @Test
    fun `a change starts a new entry`() {
        val first = check(1, "P0420")
        val changes =
            listOf(
                first.copy(stored = emptyList()),
                first.copy(pending = listOf("P0301")),
                first.copy(pending = null),
                first.copy(event = CodeEvent.CLEARED),
            )

        for (next in changes) assertThat(History().withCheck(first).withCheck(next).checks).hasSize(2)
    }

    /** A scan tells neither the lamp nor, on older cars, permanent codes. */
    @Test
    fun `what one of two checks doesn't know is no difference`() {
        val page = check(1, "P0420").copy(milOn = true, permanent = listOf("P0420"))
        val merged = History().withCheck(page).withCheck(check(2, "P0420")).checks

        assertThat(merged.single().milOn).isTrue()
        assertThat(merged.single().permanent).containsExactly("P0420")
    }

    @Test
    fun `the oldest entries give way`() {
        var history = History()
        repeat(History.MAX_ENTRIES + 5) {
            history =
                history.withCheck(check(it.toLong(), "P%04d".format(Locale.ROOT, it)))
        }

        assertThat(history.checks).hasSize(History.MAX_ENTRIES)
        assertThat(history.checks.last().firstAt).isEqualTo(5)
    }

    @Test
    fun `the file survives a restart, and a damaged one is kept aside`() =
        runTest {
            val file = File(folder.root, "history/history.json")
            val saved = check(1, "P0420")
            FileHistoryStore(file, Dispatchers.Unconfined).update { it.withCheck(saved) }
            val reopened = FileHistoryStore(file, Dispatchers.Unconfined)
            reopened.load()
            assertThat(reopened.history.value.checks).containsExactly(saved)

            file.writeText("{ broken")
            val damaged = FileHistoryStore(file, Dispatchers.Unconfined)
            damaged.update { it.withCheck(saved) }
            assertThat(File(file.path + ".damaged").readText()).isEqualTo("{ broken")
            assertThat(damaged.history.value.checks).containsExactly(saved)
        }

    /** A Persian phone must not write Persian digits, and a comma language no decimal commas. */
    @Test
    fun `the table is the same in every language`() {
        val before = Locale.getDefault()
        try {
            for (tag in listOf("en-US", "fa-IR", "de-DE")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                val table = RecordingTable(listOf(Pids.ENGINE_RPM, Pids.COOLANT_TEMP), ZoneOffset.UTC)

                assertThat(table.header()).isEqualTo("\uFEFFtime,seconds,engine_rpm [rpm],coolant_temp [°C]\r\n")
                assertThat(table.row(1_500, 1_250, mapOf("engine_rpm" to 812.25)))
                    .isEqualTo("1970-01-01 00:00:01.500,1.25,812.25,\r\n")
                assertThat(table.row(0, 0, mapOf("coolant_temp" to 0.0, "engine_rpm" to 800.0)))
                    .isEqualTo("1970-01-01 00:00:00.000,0.00,800,0\r\n")
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `recordings are written, listed and deleted`() =
        runTest {
            val store = FileRecordingStore(folder.root, Dispatchers.Unconfined, ZoneOffset.UTC) { it.name }
            val name = store.create(0, "header\r\n")
            store.append(name, "row\r\n")

            assertThat(name).isEqualTo("recording-19700101-000000.csv")
            assertThat(File(folder.root, name).readText()).isEqualTo("header\r\nrow\r\n")
            assertThat(store.list().map { it.name }).containsExactly(name)
            store.delete(name)
            assertThat(store.list()).isEmpty()
        }
}
