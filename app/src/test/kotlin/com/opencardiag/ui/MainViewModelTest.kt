package com.opencardiag.ui

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.elm.ElmProtocol
import com.opencardiag.core.obd.obd.ReadinessMonitor
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.transport.ScriptedTransport
import com.opencardiag.data.ConnectionSource
import com.opencardiag.data.DashboardLayout
import com.opencardiag.data.ScanOptions
import com.opencardiag.data.WifiEndpoint
import com.opencardiag.ui.car.CarChoice
import com.opencardiag.ui.car.YearBand
import com.opencardiag.ui.history.HistoryDependencies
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
class MainViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val logStore = FakeLogStore()
    private val reportStore = FakeReportStore()

    private fun TestScope.viewModel(
        factory: FakeTransportFactory = FakeTransportFactory(),
        settings: FakeDashboardSettings = FakeDashboardSettings(),
    ) = MainViewModel(
        factory,
        settings,
        logStore,
        reportStore,
        ScanDependencies(FakeCaptureStore(), FakeScanSettings(ScanOptions(auto = false)), appVersion = "test"),
        FakeFuelSettings(),
        HistoryDependencies(FakeHistoryStore(), FakeRecordingStore()),
        backgroundScope,
        clock = { testScheduler.currentTime },
        wallClock = { REPORT_TIME },
    )

    private fun TestScope.connectedDemo(
        factory: FakeTransportFactory = FakeTransportFactory(),
        settings: FakeDashboardSettings = FakeDashboardSettings(),
    ): MainViewModel {
        val viewModel = viewModel(factory, settings)
        viewModel.onEvent(MainEvent.Connect(ConnectionSource.Demo))
        advanceUntilIdle()
        return viewModel
    }

    /** Live polling loops forever; stop it, or runTest's final drain advances virtual time without end. */
    private fun MainViewModel.stopPolling() = onEvent(MainEvent.SetLiveActive(false))

    /** Commands sent after [action], with live polling running for [millis]. */
    private fun TestScope.sentDuring(
        factory: FakeTransportFactory,
        millis: Long,
        action: () -> Unit = {},
    ): List<String> {
        action()
        runCurrent()
        val before =
            factory.opened
                .single()
                .sentCommands.size
        advanceTimeBy(millis)
        runCurrent()
        return factory.opened
            .single()
            .sentCommands
            .drop(before)
    }

    @Test
    fun `hidden tiles are neither shown nor polled, and the choice is saved`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory()
            val settings = FakeDashboardSettings()
            val viewModel = connectedDemo(factory, settings)
            viewModel.onEvent(MainEvent.SetLiveActive(true))

            val sent = sentDuring(factory, 5_000) { viewModel.onEvent(MainEvent.ToggleTile("coolant_temp")) }

            assertThat(sent).contains("010C")
            assertThat(sent).doesNotContain("0105")
            assertThat(
                viewModel.uiState.value.live
                    .map { it.key },
            ).doesNotContain("coolant_temp")
            assertThat(viewModel.uiState.value.tileChoices).contains(TileChoice("coolant_temp", visible = false))
            assertThat(settings.layout.value.hidden).containsExactly("coolant_temp")
            viewModel.stopPolling()
        }

    /** Two values of one wideband sensor come from a single request. */
    @Test
    fun `less common values are offered but polled only once switched on`() =
        runTest(dispatcher) {
            val demo = DemoVehicle()
            val factory =
                FakeTransportFactory {
                    ScriptedTransport {
                        when (it) {
                            "0120" -> "41 20 10 00 00 00"
                            "0124" -> "41 24 80 00 40 00"
                            else -> demo.respond(it)
                        }
                    }
                }
            val viewModel = connectedDemo(factory)
            val keys = listOf("lambda_b1s1", "o2wide_b1s1")
            assertThat(viewModel.uiState.value.tileChoices)
                .containsAtLeastElementsIn(keys.map { TileChoice(it, visible = false) })
            assertThat(
                viewModel.uiState.value.live
                    .map { it.key },
            ).containsNoneIn(keys)

            keys.forEach { viewModel.onEvent(MainEvent.ToggleTile(it)) }
            viewModel.onEvent(MainEvent.SetLiveActive(true))
            runCurrent()

            val live =
                viewModel.uiState.value.live
                    .associate { it.key to it.value }
            assertThat(live).containsAtLeast("lambda_b1s1", 1.0, "o2wide_b1s1", 2.0)
            assertThat(
                factory.opened
                    .single()
                    .sentCommands
                    .count { it == "0124" },
            ).isEqualTo(1)
            viewModel.stopPolling()
        }

    @Test
    fun `permanent codes are read on CAN cars only`() =
        runTest(dispatcher) {
            val kLine = FakeTransportFactory()
            connectedDemo(kLine).onEvent(MainEvent.SelectTab(MainTab.DTC))
            advanceUntilIdle()
            assertThat(kLine.opened.single().sentCommands).doesNotContain("0A")

            val can =
                FakeTransportFactory {
                    ScriptedTransport {
                        when {
                            it == "ATDPN" -> "A6"
                            it.startsWith("AT") -> "OK"
                            it == "0100" -> "41 00 18 00 00 00"
                            it == "03" -> "43 01 04 20"
                            it == "0A" -> "4A 01 04 20"
                            else -> "NO DATA"
                        }
                    }
                }
            val viewModel = connectedDemo(can)
            viewModel.onEvent(MainEvent.SelectTab(MainTab.DTC))
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.dtc.permanent
                    .map { it.value },
            ).containsExactly("P0420")
        }

    @Test
    fun `saved layout orders the dashboard`() =
        runTest(dispatcher) {
            val settings = FakeDashboardSettings(DashboardLayout(order = listOf("module_voltage", "engine_rpm")))
            val viewModel = connectedDemo(settings = settings)

            assertThat(
                viewModel.uiState.value.live
                    .map { it.key }
                    .take(3),
            ).containsExactly("module_voltage", "engine_rpm", "vehicle_speed")
                .inOrder()

            viewModel.onEvent(MainEvent.MoveTile("engine_rpm", up = true))
            advanceUntilIdle()
            assertThat(
                viewModel.uiState.value.live
                    .first()
                    .key,
            ).isEqualTo("engine_rpm")

            viewModel.onEvent(MainEvent.ResetTiles)
            advanceUntilIdle()
            assertThat(settings.layout.value).isEqualTo(DashboardLayout())
        }

    @Test
    fun `while a chart is open only its value is polled and its history grows`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory()
            val viewModel = connectedDemo(factory)
            viewModel.onEvent(MainEvent.SetLiveActive(true))
            advanceTimeBy(2_000)

            val sent = sentDuring(factory, 5_000) { viewModel.onEvent(MainEvent.OpenChart("engine_rpm")) }

            assertThat(sent.toSet()).containsExactly("010C")
            val chart = viewModel.uiState.value.chart
            assertThat(chart?.key).isEqualTo("engine_rpm")
            assertThat(chart?.samples?.size).isGreaterThan(10)
            assertThat(chart?.samples?.all { it.value != null }).isTrue()

            val afterClose = sentDuring(factory, 3_000) { viewModel.onEvent(MainEvent.CloseChart) }
            assertThat(afterClose).containsAtLeast("010C", "0105")
            viewModel.stopPolling()
        }

    @Test
    fun `values the car stops answering become gaps in the chart`() =
        runTest(dispatcher) {
            val demo = DemoVehicle()
            var rpmAnswers = true
            val factory =
                FakeTransportFactory {
                    ScriptedTransport { if (it == "010C" && !rpmAnswers) "NO DATA" else demo.respond(it) }
                }
            val viewModel = connectedDemo(factory)
            viewModel.onEvent(MainEvent.SetLiveActive(true))
            viewModel.onEvent(MainEvent.OpenChart("engine_rpm"))
            advanceTimeBy(2_000)
            rpmAnswers = false
            advanceTimeBy(2_000)
            runCurrent()

            val samples =
                viewModel.uiState.value.chart
                    ?.samples
                    .orEmpty()
            assertThat(samples.first().value).isNotNull()
            assertThat(samples.last().value).isNull()
            // The tile keeps the last value read instead of showing zero.
            assertThat(
                viewModel.uiState.value.live
                    .first { it.key == "engine_rpm" }
                    .value,
            ).isNotNull()
            viewModel.stopPolling()
        }

    @Test
    fun `connects to the demo car and lists only supported live values`() =
        runTest(dispatcher) {
            val viewModel = connectedDemo()
            val state = viewModel.uiState.value

            assertThat(state.connection)
                .isEqualTo(ConnectionUi.Connected(null, ElmProtocol.ISO_14230_4_KWP_FAST.displayName, LinkKind.DEMO))
            assertThat(state.live.map { it.key }).containsAtLeast("engine_rpm", "coolant_temp", "module_voltage")
            assertThat(state.live.map { it.key }).doesNotContain("oil_temp")
            assertThat(state.live.all { it.value == null }).isTrue()
        }

    /** The demo car without PID 0x42, like most older K-Line ECUs; [respond] may override any answer. */
    private fun noModuleVoltageCar(respond: (String) -> String? = { null }): FakeTransportFactory {
        val demo = DemoVehicle()
        return FakeTransportFactory {
            ScriptedTransport { cmd ->
                when (cmd) {
                    "0140" -> "41 40 00 00 00 00"
                    "0142" -> "NO DATA"
                    else -> respond(cmd) ?: demo.respond(cmd)
                }
            }
        }
    }

    @Test
    fun `an ECU without PID 42 shows the adapter's battery voltage instead`() =
        runTest(dispatcher) {
            val factory = noModuleVoltageCar()
            val viewModel = connectedDemo(factory)
            assertThat(
                viewModel.uiState.value.live
                    .map { it.key },
            ).contains("module_voltage")

            val sent = sentDuring(factory, 5_000) { viewModel.onEvent(MainEvent.SetLiveActive(true)) }

            assertThat(sent).contains("ATRV")
            assertThat(sent).doesNotContain("0142")
            val volts =
                viewModel.uiState.value.live
                    .first { it.key == "module_voltage" }
                    .value
            assertThat(volts).isWithin(0.3).of(14.1)
            viewModel.stopPolling()
        }

    @Test
    fun `an ECU with PID 42 is asked for voltage and ATRV is never sent`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory()
            val viewModel = connectedDemo(factory)
            viewModel.onEvent(MainEvent.SetLiveActive(true))
            advanceTimeBy(5_000)
            runCurrent()

            val sent = factory.opened.single().sentCommands
            assertThat(sent).contains("0142")
            assertThat(sent).doesNotContain("ATRV")
            viewModel.stopPolling()
        }

    @Test
    fun `no voltage tile when neither the ECU nor the adapter reports voltage`() =
        runTest(dispatcher) {
            val viewModel = connectedDemo(noModuleVoltageCar { if (it == "ATRV") "?" else null })

            assertThat(
                viewModel.uiState.value.live
                    .map { it.key },
            ).doesNotContain("module_voltage")
        }

    @Test
    fun `a silent ECU is reported as lost even while the adapter still reads voltage`() =
        runTest(dispatcher) {
            val demo = DemoVehicle()
            var ecuSilent = false
            // The adapter keeps answering AT commands (ATRV included) while every ECU request times out.
            val factory =
                FakeTransportFactory {
                    ScriptedTransport { cmd ->
                        when {
                            cmd == "0140" -> "41 40 00 00 00 00"
                            ecuSilent && !cmd.startsWith("AT") -> null
                            else -> demo.respond(cmd)
                        }
                    }
                }
            val viewModel = connectedDemo(factory)
            assertThat(
                viewModel.uiState.value.live
                    .map { it.key },
            ).contains("module_voltage")

            ecuSilent = true
            viewModel.onEvent(MainEvent.SetLiveActive(true))
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.connection).isEqualTo(ConnectionUi.Failed(ConnectFailure.LINK_LOST))
        }

    @Test
    fun `live values update only while the live screen is active`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory()
            val viewModel = connectedDemo(factory)

            viewModel.onEvent(MainEvent.SetLiveActive(true))
            advanceTimeBy(1_000)
            runCurrent()
            val rpm =
                viewModel.uiState.value.live
                    .first { it.key == "engine_rpm" }
                    .value
            assertThat(rpm).isWithin(60.0).of(820.0)

            viewModel.onEvent(MainEvent.SetLiveActive(false))
            runCurrent()
            val sentWhenStopped =
                factory.opened
                    .single()
                    .sentCommands.size
            advanceTimeBy(5_000)
            runCurrent()
            assertThat(
                factory.opened
                    .single()
                    .sentCommands.size,
            ).isEqualTo(sentWhenStopped)
        }

    @Test
    fun `opening the trouble code tab reads codes, MIL and VIN`() =
        runTest(dispatcher) {
            val viewModel = connectedDemo()

            viewModel.onEvent(MainEvent.SelectTab(MainTab.DTC))
            advanceUntilIdle()

            val dtc = viewModel.uiState.value.dtc
            assertThat(dtc.loaded).isTrue()
            assertThat(dtc.stored.map { it.value }).containsExactly("P0133", "P0301").inOrder()
            assertThat(dtc.milOn).isTrue()
            assertThat(dtc.vin).isEqualTo("NAA99999999999999")
            val frame = dtc.freezeFrame
            assertThat(frame?.cause?.value).isEqualTo("P0133")
            assertThat(frame?.values?.associate { it.key to it.value })
                .containsAtLeast("engine_rpm", 2350.0, "coolant_temp", 95.0)
        }

    @Test
    fun `trouble code tab shows readiness monitors`() =
        runTest(dispatcher) {
            val viewModel = connectedDemo()
            viewModel.onEvent(MainEvent.SelectTab(MainTab.DTC))
            advanceUntilIdle()

            val readiness = viewModel.uiState.value.dtc.readiness
            assertThat(readiness.filterNot { it.complete }.map { it.monitor })
                .containsExactly(ReadinessMonitor.EVAPORATIVE_SYSTEM)
            assertThat(readiness.map { it.monitor }).contains(ReadinessMonitor.CATALYST)
            assertThat(viewModel.uiState.value.dtc.diesel).isFalse()
        }

    @Test
    fun `report is offered only after reading codes and carries what was read`() =
        runTest(dispatcher) {
            val viewModel = connectedDemo()
            viewModel.onEvent(MainEvent.ShareReport)
            advanceUntilIdle()
            assertThat(reportStore.saved).isEmpty()
            assertThat(viewModel.uiState.value.share).isNull()
            assertThat(viewModel.uiState.value.message).isEqualTo(UserMessage.SAVE_FAILED)

            viewModel.onEvent(MainEvent.SelectTab(MainTab.DTC))
            advanceUntilIdle()
            viewModel.onEvent(MainEvent.ShareReport)
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.share)
                .isEqualTo(ShareRequest("content://test/diagnostic-report.pdf", "application/pdf"))
            val report = reportStore.saved.single()
            assertThat(report.createdAtMillis).isEqualTo(REPORT_TIME)
            assertThat(report.vin).isEqualTo("NAA99999999999999")
            assertThat(report.stored.map { it.value }).containsExactly("P0133", "P0301")
            assertThat(report.milOn).isTrue()
            assertThat(report.readiness).isNotEmpty()
            assertThat(report.freezeFrame?.cause?.value).isEqualTo("P0133")
            assertThat(report.adapterName).isNull()
        }

    @Test
    fun `a freeze frame that cannot be read does not hide the codes`() =
        runTest(dispatcher) {
            val demo = DemoVehicle()
            // Silent on every mode 02 request: the frame read times out.
            val factory =
                FakeTransportFactory { ScriptedTransport { if (it.startsWith("02")) null else demo.respond(it) } }
            val viewModel = connectedDemo(factory)

            viewModel.onEvent(MainEvent.SelectTab(MainTab.DTC))
            advanceUntilIdle()

            val dtc = viewModel.uiState.value.dtc
            assertThat(dtc.readFailed).isFalse()
            assertThat(dtc.stored.map { it.value }).containsExactly("P0133", "P0301").inOrder()
            assertThat(dtc.freezeFrame).isNull()
            assertThat(viewModel.uiState.value.connection).isInstanceOf(ConnectionUi.Connected::class.java)
        }

    @Test
    fun `clearing codes needs explicit confirmation`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory()
            val viewModel = connectedDemo(factory)
            viewModel.onEvent(MainEvent.SelectTab(MainTab.DTC))
            advanceUntilIdle()

            viewModel.onEvent(MainEvent.RequestClear)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.showClearConfirm).isTrue()
            assertThat(factory.opened.single().sentCommands).doesNotContain("04")

            viewModel.onEvent(MainEvent.DismissClear)
            advanceUntilIdle()
            assertThat(factory.opened.single().sentCommands).doesNotContain("04")

            viewModel.onEvent(MainEvent.RequestClear)
            viewModel.onEvent(MainEvent.ConfirmClear)
            advanceUntilIdle()
            val state = viewModel.uiState.value
            assertThat(
                factory.opened
                    .single()
                    .sentCommands
                    .count { it == "04" },
            ).isEqualTo(1)
            assertThat(state.message).isEqualTo(UserMessage.CODES_CLEARED)
            assertThat(state.dtc.stored).isEmpty()
            assertThat(state.dtc.milOn).isFalse()
            assertThat(state.dtc.freezeFrame).isNull()
        }

    @Test
    fun `log of a failed connection can be shared`() =
        runTest(dispatcher) {
            val viewModel = connectedDemo(FakeTransportFactory { ScriptedTransport { null } })
            assertThat(viewModel.uiState.value.canShareLog).isTrue()

            viewModel.onEvent(MainEvent.ShareLog)
            advanceUntilIdle()

            assertThat(
                viewModel.uiState.value.share,
            ).isEqualTo(ShareRequest("content://test/adapter-log.txt", "text/plain"))
            val text = logStore.saved.orEmpty()
            assertThat(text).contains("# source demo")
            assertThat(text).contains("> ATZ")
            assertThat(text).contains("! timeout after")
            assertThat(text).contains("# connection failed: ADAPTER_NO_ANSWER")

            viewModel.onEvent(MainEvent.ShareHandled)
            assertThat(viewModel.uiState.value.share).isNull()
        }

    @Test
    fun `log of a Bluetooth failure names neither adapter nor address`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory().apply { failOpen = true }
            val viewModel = viewModel(factory)
            viewModel.onEvent(MainEvent.Connect(ConnectionSource.Bluetooth(FakeTransportFactory.ADAPTER)))
            advanceUntilIdle()
            viewModel.onEvent(MainEvent.ShareLog)
            advanceUntilIdle()

            val text = logStore.saved.orEmpty()
            assertThat(text).contains("# source bluetooth")
            assertThat(text).contains("# opening the link failed: IOException")
            assertThat(text).contains("# connection failed: BLUETOOTH")
            assertThat(text).doesNotContain(FakeTransportFactory.ADAPTER.address)
            assertThat(text).doesNotContain(FakeTransportFactory.ADAPTER.name)
        }

    @Test
    fun `log covers a whole session, masks the VIN and restarts on the next connect`() =
        runTest(dispatcher) {
            val viewModel = connectedDemo()
            viewModel.onEvent(MainEvent.SelectTab(MainTab.DTC))
            advanceUntilIdle()
            viewModel.onEvent(MainEvent.Disconnect)
            advanceUntilIdle()
            viewModel.onEvent(MainEvent.ShareLog)
            advanceUntilIdle()

            val first = logStore.saved.orEmpty()
            assertThat(first).contains("# connected;")
            assertThat(first).contains("> 03")
            assertThat(first).contains("[VIN hidden; WMI NAA]")
            assertThat(first).doesNotContain("NAA99999999999999")
            assertThat(first).contains("# disconnected by the user")

            viewModel.onEvent(MainEvent.Connect(ConnectionSource.Demo))
            advanceUntilIdle()
            viewModel.onEvent(MainEvent.ShareLog)
            advanceUntilIdle()
            assertThat(logStore.saved).doesNotContain("disconnected by the user")
        }

    @Test
    fun `failing to save the log is reported`() =
        runTest(dispatcher) {
            logStore.failSave = true
            val viewModel = connectedDemo(FakeTransportFactory { ScriptedTransport { null } })
            viewModel.onEvent(MainEvent.ShareLog)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.message).isEqualTo(UserMessage.SAVE_FAILED)
            assertThat(viewModel.uiState.value.share).isNull()
        }

    @Test
    fun `silent adapter is reported`() =
        runTest(dispatcher) {
            val viewModel = connectedDemo(FakeTransportFactory { ScriptedTransport { null } })
            assertThat(viewModel.uiState.value.connection)
                .isEqualTo(ConnectionUi.Failed(ConnectFailure.ADAPTER_NO_ANSWER))
        }

    @Test
    fun `car that never answers is reported`() =
        runTest(dispatcher) {
            val factory =
                FakeTransportFactory { ScriptedTransport { if (it.startsWith("AT")) "OK" else "UNABLE TO CONNECT" } }
            val viewModel = connectedDemo(factory)
            assertThat(viewModel.uiState.value.connection).isEqualTo(ConnectionUi.Failed(ConnectFailure.NO_ECU))
        }

    @Test
    fun `bluetooth failure is reported and retry reconnects`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory().apply { failOpen = true }
            val viewModel = connectedDemo(factory)
            assertThat(viewModel.uiState.value.connection).isEqualTo(ConnectionUi.Failed(ConnectFailure.BLUETOOTH))

            factory.failOpen = false
            viewModel.onEvent(MainEvent.Retry)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.connection).isInstanceOf(ConnectionUi.Connected::class.java)
        }

    @Test
    fun `wifi adapter connects with its address shown, and an unreachable one is reported as a wifi failure`() =
        runTest(dispatcher) {
            val wifi = ConnectionSource.Wifi(WifiEndpoint.DEFAULT_HOST, WifiEndpoint.DEFAULT_PORT)
            val factory = FakeTransportFactory().apply { failOpen = true }
            val viewModel = viewModel(factory)
            viewModel.onEvent(MainEvent.Connect(wifi))
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.connection).isEqualTo(ConnectionUi.Failed(ConnectFailure.WIFI))

            factory.failOpen = false
            viewModel.onEvent(MainEvent.Retry)
            advanceUntilIdle()
            val connected = viewModel.uiState.value.connection as ConnectionUi.Connected
            assertThat(connected.adapterName).isEqualTo("192.168.0.10:35000")
            assertThat(connected.link).isEqualTo(LinkKind.WIFI)
            viewModel.stopPolling()
        }

    @Test
    fun `adapter that stops answering during live data is reported as lost`() =
        runTest(dispatcher) {
            val demo = DemoVehicle()
            var silent = false
            val viewModel =
                connectedDemo(FakeTransportFactory { ScriptedTransport { if (silent) null else demo.respond(it) } })

            silent = true
            viewModel.onEvent(MainEvent.SetLiveActive(true))
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.connection).isEqualTo(ConnectionUi.Failed(ConnectFailure.LINK_LOST))
            assertThat(viewModel.uiState.value.live).isEmpty()
        }

    @Test
    fun `chosen ECU profile is tried first`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory()
            val viewModel = viewModel(factory)
            viewModel.onEvent(MainEvent.SelectEcu("ezu"))
            viewModel.onEvent(MainEvent.Connect(ConnectionSource.Bluetooth(FakeTransportFactory.ADAPTER)))
            advanceUntilIdle()

            val sent = factory.opened.single().sentCommands
            assertThat(sent.first { it.startsWith("ATSP") }).isEqualTo("ATSP6")
            assertThat(viewModel.uiState.value.connection)
                .isEqualTo(
                    ConnectionUi.Connected(
                        "OBDII",
                        ElmProtocol.ISO_15765_4_CAN_11BIT_500K.displayName,
                        LinkKind.BLUETOOTH,
                    ),
                )
        }

    @Test
    fun `a picked car replaces a chosen ECU profile and the other way round`() =
        runTest(dispatcher) {
            val viewModel = viewModel(FakeTransportFactory())
            val corolla = CarChoice("toyota", "corolla", YearBand.FROM_2008)

            viewModel.onEvent(MainEvent.SelectEcu("ezu"))
            viewModel.onEvent(MainEvent.SelectCar(corolla))
            assertThat(viewModel.uiState.value.car).isEqualTo(corolla)
            assertThat(viewModel.uiState.value.ecuProfileId).isNull()

            viewModel.onEvent(MainEvent.SelectEcu("ezu"))
            assertThat(viewModel.uiState.value.car).isNull()
            assertThat(viewModel.uiState.value.ecuProfileId).isEqualTo("ezu")

            viewModel.onEvent(MainEvent.SelectCar(null))
            assertThat(viewModel.uiState.value.car).isNull()
            assertThat(viewModel.uiState.value.ecuProfileId).isNull()
        }

    @Test
    fun `an Iranian car with a named ECU tries that ECU first`() =
        runTest(dispatcher) {
            val factory = FakeTransportFactory()
            val viewModel = viewModel(factory)
            viewModel.onEvent(MainEvent.SelectCar(CarChoice("ikco", "dena", ecuProfileId = "ezu")))
            assertThat(viewModel.uiState.value.ecuProfileId).isEqualTo("ezu")

            viewModel.onEvent(MainEvent.Connect(ConnectionSource.Bluetooth(FakeTransportFactory.ADAPTER)))
            advanceUntilIdle()

            val sent = factory.opened.single().sentCommands
            assertThat(sent.first { it.startsWith("ATSP") }).isEqualTo("ATSP6")
        }
}

private const val REPORT_TIME = 1_765_000_000_000L
