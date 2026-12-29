package com.opencardiag.ui.scan

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.capture.CodeChange
import com.opencardiag.core.obd.capture.ScanStep
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.transport.ScriptedTransport
import com.opencardiag.data.ConnectionSource
import com.opencardiag.data.ScanOptions
import com.opencardiag.ui.ConnectionUi
import com.opencardiag.ui.FakeCaptureStore
import com.opencardiag.ui.FakeDashboardSettings
import com.opencardiag.ui.FakeFuelSettings
import com.opencardiag.ui.FakeHistoryStore
import com.opencardiag.ui.FakeLogStore
import com.opencardiag.ui.FakeRecordingStore
import com.opencardiag.ui.FakeReportStore
import com.opencardiag.ui.FakeScanSettings
import com.opencardiag.ui.FakeTransportFactory
import com.opencardiag.ui.MainEvent
import com.opencardiag.ui.MainTab
import com.opencardiag.ui.MainViewModel
import com.opencardiag.ui.ShareRequest
import com.opencardiag.ui.UserMessage
import com.opencardiag.ui.history.HistoryDependencies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScanFlowTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = FakeCaptureStore()
    private val history = FakeHistoryStore()
    private val settings = FakeScanSettings()
    private val bluetooth = ConnectionSource.Bluetooth(FakeTransportFactory.ADAPTER)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.connect(
        source: ConnectionSource,
        factory: FakeTransportFactory = FakeTransportFactory(),
    ): MainViewModel {
        val viewModel =
            MainViewModel(
                factory,
                FakeDashboardSettings(),
                FakeLogStore(),
                FakeReportStore(),
                ScanDependencies(store, settings, appVersion = "9.9.9"),
                FakeFuelSettings(),
                HistoryDependencies(history, FakeRecordingStore()),
                backgroundScope,
                clock = { testScheduler.currentTime },
                wallClock = { 1_765_000_000_000L },
            )
        viewModel.onEvent(MainEvent.Connect(source))
        advanceUntilIdle()
        return viewModel
    }

    private fun MainViewModel.scan(event: ScanEvent) = onEvent(MainEvent.Scan(event))

    private val MainViewModel.scan get() = uiState.value.scan

    /** A demo car that calls [onCommand] for every request, to act in the middle of a scan. */
    private fun watchedCar(onCommand: (String) -> Unit): FakeTransportFactory {
        val demo = DemoVehicle()
        return FakeTransportFactory { ScriptedTransport { demo.respond(it).also { _ -> onCommand(it) } } }
    }

    @Test
    fun `a scan saves a file, shows the result and says so`() =
        runTest(dispatcher) {
            val viewModel = connect(ConnectionSource.Demo)
            viewModel.scan(ScanEvent.Start)
            advanceUntilIdle()

            val capture = store.files.values.single()
            assertThat(capture.complete).isTrue()
            assertThat(capture.info.app).isEqualTo("9.9.9")
            assertThat(capture.info.source).isEqualTo("demo")
            assertThat(capture.info.createdAt).isEqualTo("2025-12-06T05:46:40Z")
            assertThat(viewModel.scan.isRunning).isFalse()
            assertThat(viewModel.scan.saved.map { it.name }).containsExactly("scan-1.json")
            assertThat(
                viewModel.scan.result
                    ?.summary
                    ?.ecuNames,
            ).isNotEmpty()
            assertThat(viewModel.uiState.value.message).isEqualTo(UserMessage.SCAN_SAVED)
        }

    @Test
    fun `a real car is scanned by itself the first time only`() =
        runTest(dispatcher) {
            val viewModel = connect(bluetooth)
            assertThat(store.files).hasSize(1)

            viewModel.onEvent(MainEvent.Connect(bluetooth))
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.connection).isInstanceOf(ConnectionUi.Connected::class.java)
            assertThat(store.files).hasSize(1)

            viewModel.scan(ScanEvent.Start)
            advanceUntilIdle()
            assertThat(store.files).hasSize(2)
        }

    @Test
    fun `nothing is scanned by itself for the demo car or when switched off`() =
        runTest(dispatcher) {
            connect(ConnectionSource.Demo)
            settings.options.value = ScanOptions(auto = false)
            connect(bluetooth)

            assertThat(store.files).isEmpty()
        }

    /** Regression: scanning the demo car marked every car with the same sensors as already scanned. */
    @Test
    fun `scanning the demo car does not stop the first automatic scan of a real one`() =
        runTest(dispatcher) {
            connect(ConnectionSource.Demo).scan(ScanEvent.Start)
            advanceUntilIdle()
            connect(bluetooth)

            assertThat(store.files.values.map { it.info.source }).containsExactly("demo", "bluetooth").inOrder()
        }

    /** The fingerprint is stored on the phone, so it must not name the car. */
    @Test
    fun `remembering a scanned car keeps no VIN`() =
        runTest(dispatcher) {
            connect(bluetooth)
            assertThat(settings.scanned.single()).doesNotContain("NAA")
        }

    @Test
    fun `stopping keeps what was read and lets the car be scanned again`() =
        runTest(dispatcher) {
            var viewModel: MainViewModel? = null
            viewModel = connect(bluetooth, watchedCar { if (it == "03") viewModel?.scan(ScanEvent.Stop) })
            // The first automatic scan ran before the view model was known here; stop the second one.
            store.files.clear()
            settings.scanned.clear()
            viewModel.scan(ScanEvent.Start)
            advanceUntilIdle()

            val capture = store.files.values.single()
            assertThat(capture.complete).isFalse()
            assertThat(capture.exchanges.map { it.step }).contains(ScanStep.LIVE)
            assertThat(capture.exchanges.map { it.step }).doesNotContain(ScanStep.MAKER_DATA)
            assertThat(settings.scanned).isEmpty()
            assertThat(viewModel.scan.isRunning).isFalse()
            assertThat(viewModel.scan.result?.complete).isFalse()
        }

    @Test
    fun `disconnecting in the middle ends the scan and keeps what was read`() =
        runTest(dispatcher) {
            var viewModel: MainViewModel? = null
            val car = watchedCar { if (it == "2105") viewModel?.onEvent(MainEvent.Disconnect) }
            viewModel = connect(ConnectionSource.Demo, car)
            viewModel.scan(ScanEvent.Start)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.connection).isEqualTo(ConnectionUi.Disconnected)
            assertThat(viewModel.scan.isRunning).isFalse()
            assertThat(
                store.files.values
                    .single()
                    .complete,
            ).isFalse()
        }

    /** Regression: every request for codes had to wait for a whole batch of the scan, over a minute on K-Line. */
    @Test
    fun `a scan pauses while the user reads trouble codes, then goes on`() =
        runTest(dispatcher) {
            var viewModel: MainViewModel? = null
            val car = watchedCar { if (it == "2105") viewModel?.onEvent(MainEvent.SelectTab(MainTab.DTC)) }
            viewModel = connect(ConnectionSource.Demo, car)
            viewModel.scan(ScanEvent.Start)
            advanceUntilIdle()

            val sent = car.opened.single().sentCommands
            // The scan asked for codes earlier, so the last "03" is the user's; the freeze frame ends that read.
            val reading = sent.subList(sent.lastIndexOf("03"), sent.lastIndexOf("020D00"))
            assertThat(reading).contains("0902")
            assertThat(reading.filter { it.startsWith("21") || it.startsWith("ATSH") }).isEmpty()
            assertThat(viewModel.uiState.value.dtc.loaded).isTrue()
            assertThat(
                store.files.values
                    .single()
                    .complete,
            ).isTrue()
        }

    @Test
    fun `manufacturer data can be left out`() =
        runTest(dispatcher) {
            settings.options.value = ScanOptions(makerData = false)
            val factory = FakeTransportFactory()
            connect(ConnectionSource.Demo, factory).scan(ScanEvent.Start)
            advanceUntilIdle()

            assertThat(
                factory.opened
                    .single()
                    .sentCommands
                    .filter { it.startsWith("21") || it.startsWith("1A") },
            ).isEmpty()
        }

    @Test
    fun `live values keep updating during a scan`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory()
            val viewModel = connect(ConnectionSource.Demo, factory)
            viewModel.scan(ScanEvent.Start)
            viewModel.onEvent(MainEvent.SetLiveActive(true))
            repeat(20) { runCurrent() }

            assertThat(
                viewModel.uiState.value.live
                    .first { it.key == "engine_rpm" }
                    .value,
            ).isNotNull()
            viewModel.onEvent(MainEvent.SetLiveActive(false))
            advanceUntilIdle()
            assertThat(
                store.files.values
                    .single()
                    .complete,
            ).isTrue()
        }

    @Test
    fun `a full disk is reported but the result still shows`() =
        runTest(dispatcher) {
            store.failSave = true
            val viewModel = connect(bluetooth)

            assertThat(viewModel.uiState.value.message).isEqualTo(UserMessage.SAVE_FAILED)
            assertThat(viewModel.scan.result).isNotNull()
            assertThat(
                viewModel.scan.result
                    ?.fileName,
            ).isNull()
            // Not remembered as scanned: nothing was kept.
            assertThat(settings.scanned).isEmpty()
        }

    @Test
    fun `saved scans can be opened, shared and, after asking, deleted`() =
        runTest(dispatcher) {
            val viewModel = connect(ConnectionSource.Demo)
            viewModel.scan(ScanEvent.Start)
            advanceUntilIdle()
            viewModel.onEvent(MainEvent.Disconnect)
            advanceUntilIdle()

            viewModel.scan(ScanEvent.Open("scan-1.json"))
            viewModel.scan(ScanEvent.Share("scan-1.json"))
            advanceUntilIdle()
            assertThat(
                viewModel.scan.result
                    ?.fileName,
            ).isEqualTo("scan-1.json")
            assertThat(viewModel.uiState.value.share)
                .isEqualTo(ShareRequest("content://test/scan-1.json", "application/json"))

            viewModel.scan(ScanEvent.RequestDelete("scan-1.json"))
            viewModel.scan(ScanEvent.DismissDelete)
            viewModel.scan(ScanEvent.ConfirmDelete)
            advanceUntilIdle()
            assertThat(store.files).hasSize(1)

            viewModel.scan(ScanEvent.RequestDelete("scan-1.json"))
            viewModel.scan(ScanEvent.ConfirmDelete)
            advanceUntilIdle()
            assertThat(store.files).isEmpty()
            assertThat(viewModel.scan.saved).isEmpty()
            assertThat(viewModel.scan.result).isNull()

            viewModel.scan(ScanEvent.Open("scan-1.json"))
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.message).isEqualTo(UserMessage.SCAN_UNREADABLE)
        }

    @Test
    fun `the leak test is sent only after confirmation, and never by a scan`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory()
            val viewModel = connect(ConnectionSource.Demo, factory)
            val sent = factory.opened.single().sentCommands
            viewModel.scan(ScanEvent.Start)
            viewModel.onEvent(MainEvent.RequestEvapTest)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.showEvapConfirm).isTrue()
            viewModel.onEvent(MainEvent.DismissEvapTest)
            advanceUntilIdle()
            assertThat(sent.filter { it.startsWith("08") }).isEmpty()

            viewModel.onEvent(MainEvent.RequestEvapTest)
            viewModel.onEvent(MainEvent.ConfirmEvapTest)
            advanceUntilIdle()
            assertThat(sent.filter { it.startsWith("08") }).containsExactly("0800", "08010000000000").inOrder()
            assertThat(viewModel.uiState.value.message).isEqualTo(UserMessage.EVAP_STARTED)
            assertThat(viewModel.uiState.value.showEvapConfirm).isFalse()
        }

    @Test
    fun `the codes of a finished scan join the history`() =
        runTest(dispatcher) {
            val viewModel = connect(ConnectionSource.Demo)
            viewModel.scan(ScanEvent.Start)
            advanceUntilIdle()

            val check =
                history.history.value.checks
                    .single()
            assertThat(check.stored).containsExactly("P0133", "P0301")
            assertThat(check.car.isDemo).isTrue()
        }

    @Test
    fun `picking two scans compares them`() =
        runTest(dispatcher) {
            val viewModel = connect(ConnectionSource.Demo)
            repeat(2) {
                viewModel.scan(ScanEvent.Start)
                advanceUntilIdle()
            }
            viewModel.scan(ScanEvent.SetPicking(true))
            viewModel.scan(ScanEvent.Pick("scan-1.json"))
            viewModel.scan(ScanEvent.Pick("scan-1.json"))
            assertThat(viewModel.scan.picked).isEmpty()

            viewModel.scan(ScanEvent.Pick("scan-1.json"))
            viewModel.scan(ScanEvent.Pick("scan-2.json"))
            advanceUntilIdle()

            assertThat(viewModel.scan.picked).isNull()
            assertThat(
                viewModel.scan.comparison
                    ?.codes
                    ?.map { it.change }
                    ?.distinct(),
            ).containsExactly(CodeChange.STILL_THERE)
        }
}
