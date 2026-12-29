package com.opencardiag.ui.history

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.transport.ScriptedTransport
import com.opencardiag.data.CodeEvent
import com.opencardiag.data.ConnectionSource
import com.opencardiag.data.ScanOptions
import com.opencardiag.report.toReport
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
import com.opencardiag.ui.MainViewModel
import com.opencardiag.ui.ShareRequest
import com.opencardiag.ui.UserMessage
import com.opencardiag.ui.scan.ScanDependencies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryFlowTest {
    private val dispatcher = StandardTestDispatcher()
    private val history = FakeHistoryStore()
    private val recordings = FakeRecordingStore()
    private val checks get() = history.history.value.checks

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** @param special answers that differ from the demo car's. */
    private fun TestScope.connect(special: (String) -> String? = { null }): MainViewModel {
        val demo = DemoVehicle()
        val viewModel =
            MainViewModel(
                FakeTransportFactory { ScriptedTransport { special(it) ?: demo.respond(it) } },
                FakeDashboardSettings(),
                FakeLogStore(),
                FakeReportStore(),
                ScanDependencies(FakeCaptureStore(), FakeScanSettings(ScanOptions(auto = false)), appVersion = "test"),
                FakeFuelSettings(),
                HistoryDependencies(history, recordings),
                backgroundScope,
                clock = { testScheduler.currentTime },
                wallClock = { testScheduler.currentTime },
            )
        viewModel.onEvent(MainEvent.Connect(ConnectionSource.Demo))
        advanceUntilIdle()
        return viewModel
    }

    private fun TestScope.readCodes(viewModel: MainViewModel) {
        viewModel.onEvent(MainEvent.ReadDtcs)
        advanceUntilIdle()
    }

    private fun TestScope.live(
        viewModel: MainViewModel,
        seconds: Int,
    ) {
        viewModel.onEvent(MainEvent.SetLiveActive(true))
        advanceTimeBy(seconds * 1_000L)
        runCurrent()
    }

    /** Pending codes that weren't read must be told apart from none, on the page, in the report and in the history. */
    @Test
    fun `codes that could not be read are not shown as none`() =
        runTest(dispatcher) {
            val viewModel = connect { if (it == "07") "CAN ERROR" else null }
            readCodes(viewModel)

            val state = viewModel.uiState.value
            assertThat(state.dtc.loaded).isTrue()
            assertThat(state.dtc.failed).containsExactly(DtcKind.PENDING)
            assertThat(state.toReport(0)?.unread).containsExactly(DtcKind.PENDING)
            assertThat(checks.single().pending).isNull()
        }

    @Test
    fun `a car that answers has nothing unread`() =
        runTest(dispatcher) {
            val viewModel = connect()
            readCodes(viewModel)

            assertThat(viewModel.uiState.value.dtc.failed).isEmpty()
            assertThat(checks.single().pending).isEmpty()
        }

    @Test
    fun `a failed read leaves no trace in the history`() =
        runTest(dispatcher) {
            val viewModel = connect { if (it == "03") "CAN ERROR" else null }
            readCodes(viewModel)

            assertThat(viewModel.uiState.value.dtc.readFailed).isTrue()
            assertThat(checks).isEmpty()
        }

    @Test
    fun `reading twice extends the entry, clearing adds its own`() =
        runTest(dispatcher) {
            val viewModel = connect()
            readCodes(viewModel)
            readCodes(viewModel)
            assertThat(checks.single().times).isEqualTo(2)

            viewModel.onEvent(MainEvent.RequestClear)
            viewModel.onEvent(MainEvent.ConfirmClear)
            advanceUntilIdle()

            assertThat(checks.map { it.event }).contains(CodeEvent.CLEARED)
            assertThat(checks.last().stored).containsExactly("P0133", "P0301")
        }

    @Test
    fun `clearing that failed is not recorded as cleared`() =
        runTest(dispatcher) {
            val viewModel = connect { if (it == "04") "7F 04 22" else null }
            readCodes(viewModel)
            viewModel.onEvent(MainEvent.RequestClear)
            viewModel.onEvent(MainEvent.ConfirmClear)
            advanceUntilIdle()

            assertThat(checks.map { it.event }).doesNotContain(CodeEvent.CLEARED)
        }

    @Test
    fun `the whole history is deleted only after confirmation`() =
        runTest(dispatcher) {
            val viewModel = connect()
            readCodes(viewModel)
            viewModel.onEvent(MainEvent.History(HistoryEvent.RequestDelete(HistoryItem.AllChecks)))
            viewModel.onEvent(MainEvent.History(HistoryEvent.DismissDelete))
            viewModel.onEvent(MainEvent.History(HistoryEvent.ConfirmDelete))
            advanceUntilIdle()
            assertThat(checks).hasSize(1)

            viewModel.onEvent(MainEvent.History(HistoryEvent.RequestDelete(HistoryItem.AllChecks)))
            viewModel.onEvent(MainEvent.History(HistoryEvent.ConfirmDelete))
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.history.checks).isEmpty()
        }

    @Test
    fun `a recording has every value in every row, also while a chart is open`() =
        runTest(dispatcher) {
            val viewModel = connect()
            live(viewModel, seconds = 1)
            viewModel.onEvent(MainEvent.StartRecording)
            viewModel.onEvent(MainEvent.OpenChart("engine_rpm"))
            live(viewModel, seconds = 10)
            val rows = viewModel.uiState.value.recording.rows
            viewModel.onEvent(MainEvent.StopRecording)
            viewModel.onEvent(MainEvent.SetLiveActive(false))
            advanceUntilIdle()

            val lines =
                recordings.files.values
                    .single()
                    .trim()
                    .lines()
            assertThat(rows).isGreaterThan(5)
            assertThat(lines).hasSize(rows + 1)
            assertThat(lines.map { it.split(",").size }.distinct()).hasSize(1)
            // The first row can stem from a round that began before the recording, with the chart's value only.
            assertThat(lines.drop(1).flatMap { it.split(",") }).doesNotContain("")
            assertThat(viewModel.uiState.value.message).isEqualTo(UserMessage.RECORDING_SAVED)
            assertThat(viewModel.uiState.value.recording.isRecording).isFalse()
            assertThat(
                viewModel.uiState.value.history.recordings,
            ).hasSize(1)
        }

    @Test
    fun `leaving the page pauses, disconnecting saves what there is`() =
        runTest(dispatcher) {
            val viewModel = connect()
            viewModel.onEvent(MainEvent.StartRecording)
            live(viewModel, seconds = 3)
            viewModel.onEvent(MainEvent.SetLiveActive(false))
            val rows = viewModel.uiState.value.recording.rows
            advanceTimeBy(10_000)
            assertThat(viewModel.uiState.value.recording.isPaused).isTrue()
            assertThat(viewModel.uiState.value.recording.rows).isEqualTo(rows)

            viewModel.onEvent(MainEvent.Disconnect)
            runCurrent()
            val text = recordings.files.values.single()
            assertThat(text.trim().lines()).hasSize(rows + 1)
        }

    @Test
    fun `a full disk ends the recording and says so`() =
        runTest(dispatcher) {
            recordings.failAppend = true
            val viewModel = connect()
            viewModel.onEvent(MainEvent.StartRecording)
            live(viewModel, seconds = 30)
            viewModel.onEvent(MainEvent.SetLiveActive(false))
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.recording.isRecording).isFalse()
            assertThat(viewModel.uiState.value.message).isEqualTo(UserMessage.SAVE_FAILED)
        }

    @Test
    fun `a recording is shared as CSV`() =
        runTest(dispatcher) {
            val viewModel = connect()
            viewModel.onEvent(MainEvent.History(HistoryEvent.ShareRecording("recording-1.csv")))
            advanceUntilIdle()

            val expected = ShareRequest("content://test/recording-1.csv", "text/csv")
            assertThat(viewModel.uiState.value.share).isEqualTo(expected)
        }
}
