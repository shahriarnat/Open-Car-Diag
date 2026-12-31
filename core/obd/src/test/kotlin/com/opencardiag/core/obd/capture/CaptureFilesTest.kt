package com.opencardiag.core.obd.capture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.ObdResult
import com.opencardiag.core.obd.elm.ElmSession
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.vehicle.Confidence
import com.opencardiag.core.obd.vehicle.IranianEcuCatalog
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.File

/**
 * Runs over every scan in `src/test/resources/captures`. To teach the app a new car, put its scan file there: this
 * test then replays the car on every build, so nothing learned from it can break unnoticed.
 */
class CaptureFilesTest {
    private val files =
        File("src/test/resources/captures")
            .listFiles { file -> file.extension == "json" }
            .orEmpty()
            .sortedBy { it.name }

    @Test
    fun `there are scans to check`() = assertThat(files).isNotEmpty()

    @Test
    fun `no scan contains a whole VIN`() {
        for ((name, capture) in captures()) {
            assertWithMessage(name).that(capture.vin.orEmpty().takeLast(HIDDEN)).doesNotContainMatch("[A-Z0-9]")
            val answers = capture.exchanges.filter { it.command in VinMask.COMMANDS }
            for (answer in answers) assertWithMessage(name).that(VinMask.find(answer.lines)).isNull()
        }
    }

    @Test
    fun `every scan can be summarised and shows live values`() {
        for ((name, capture) in captures()) {
            assertWithMessage(name).that(capture.summarize().values).isNotEmpty()
        }
    }

    @Test
    fun `the app connects to every scanned car and reads the same values`() {
        for ((name, capture) in captures()) {
            runTest {
                val client = ObdClient(ElmSession(CaptureReplay(capture).transport()))
                val link = client.connect(IranianEcuCatalog.fallbackOrder)
                assertWithMessage(name).that(link?.protocol).isEqualTo(capture.protocol)
                val expected = capture.summarize().stored
                val stored = client.readDtcs(DtcKind.STORED)
                assertWithMessage(name)
                    .that((stored as? ObdResult.Success)?.value)
                    .isEqualTo(expected)
            }
        }
    }

    /** "Verified" is a promise to the user: some scan must have reached exactly this ECU in exactly this way. */
    @Test
    fun `every verified ECU profile was used in a scan of a real car`() {
        val real = captures().map { it.second }.filter { it.info.source != "demo" }
        for (profile in IranianEcuCatalog.profiles.filter { it.confidence == Confidence.VERIFIED }) {
            val proof =
                real.filter {
                    it.protocol == profile.protocol &&
                        it.header == profile.header &&
                        it.summarize().ecu?.displayName == profile.ecuName
                }
            assertWithMessage(profile.id).that(proof).isNotEmpty()
        }
    }

    private fun captures() =
        files.map { it.name to checkNotNull(VehicleCapture.fromJson(it.readText())) { "${it.name} is not a scan" } }

    private companion object {
        /** Characters of a VIN that identify one particular car. */
        const val HIDDEN = 6
    }
}
