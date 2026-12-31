package com.opencardiag.ui.fuel

import com.google.common.truth.Truth.assertThat
import com.opencardiag.core.obd.fuel.FuelMethod
import com.opencardiag.core.obd.fuel.FuelObstacle
import com.opencardiag.core.obd.fuel.FuelSupport
import com.opencardiag.core.obd.transport.DemoVehicle
import com.opencardiag.core.obd.transport.ScriptedTransport
import com.opencardiag.data.CarFuelSettings
import com.opencardiag.data.ConnectionSource
import com.opencardiag.data.ScanOptions
import com.opencardiag.ui.ConnectFailure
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
import com.opencardiag.ui.MainViewModel
import com.opencardiag.ui.history.HistoryDependencies
import com.opencardiag.ui.history.HistoryEvent
import com.opencardiag.ui.history.HistoryItem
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
class FuelFlowTest {
    private val dispatcher = StandardTestDispatcher()
    private val settings = FakeFuelSettings()
    private val history = FakeHistoryStore()
    private val trips get() = history.history.value.trips
    private val bluetooth = ConnectionSource.Bluetooth(FakeTransportFactory.ADAPTER)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Drives at a constant speed; reports manifold pressure but no air flow, like many K-Line cars. */
    private class SteadyCar(
        private val special: (String) -> String? = { null },
    ) {
        var kmh = 100
        var isSilent = false
        var skipsSpeed = false
        private val demo = DemoVehicle()
        val factory = FakeTransportFactory { ScriptedTransport { if (isSilent) null else respond(it) } }
        val asked get() = factory.opened.last().sentCommands

        private fun respond(command: String): String =
            special(command) ?: when (command) {
                "010B" -> "41 0B 32"
                "010C" -> "41 0C 27 10"
                "010D" -> if (skipsSpeed) "NO DATA" else "41 0D " + kmh.toString(radix = 16).padStart(2, '0')
                else -> demo.respond(command)
            }
    }

    private fun TestScope.open(
        car: SteadyCar,
        source: ConnectionSource = bluetooth,
    ): MainViewModel {
        val viewModel =
            MainViewModel(
                car.factory,
                FakeDashboardSettings(),
                FakeLogStore(),
                FakeReportStore(),
                ScanDependencies(FakeCaptureStore(), FakeScanSettings(ScanOptions(auto = false)), appVersion = "test"),
                settings,
                HistoryDependencies(history, FakeRecordingStore()),
                backgroundScope,
                clock = { testScheduler.currentTime },
                wallClock = { testScheduler.currentTime },
            )
        connect(viewModel, source)
        return viewModel
    }

    private fun TestScope.connect(
        viewModel: MainViewModel,
        source: ConnectionSource = bluetooth,
    ) {
        viewModel.onEvent(MainEvent.Connect(source))
        advanceUntilIdle()
        viewModel.fuel(FuelEvent.SetActive(true))
        drive(seconds = 2)
    }

    private fun TestScope.drive(seconds: Int) {
        advanceTimeBy(seconds * 1_000L)
        runCurrent()
    }

    private fun MainViewModel.fuel(event: FuelEvent) = onEvent(MainEvent.Fuel(event))

    /** Measuring loops forever; stop it, or runTest's final drain advances virtual time without end. */
    private fun MainViewModel.closePage() = fuel(FuelEvent.SetActive(false))

    private val MainViewModel.fuel get() = uiState.value.fuel

    private val MainViewModel.average get() = checkNotNull(fuel.use?.averageKmPerLitre)

    @Test
    fun `no number is shown before the engine size is known`() =
        runTest(dispatcher) {
            val car = SteadyCar()
            val viewModel = open(car)

            assertThat(viewModel.fuel.method).isEqualTo(FuelMethod.MANIFOLD_PRESSURE)
            assertThat(viewModel.fuel.needsEngineSize).isTrue()
            assertThat(viewModel.fuel.use).isNull()
            assertThat(viewModel.fuel.isMeasuring).isFalse()
            val before = car.asked.size
            drive(seconds = 10)
            assertThat(car.asked).hasSize(before)
        }

    @Test
    fun `the engine size starts the measurement and is remembered`() =
        runTest(dispatcher) {
            val viewModel = open(SteadyCar())
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 60)

            assertThat(viewModel.fuel.isMeasuring).isTrue()
            assertThat(viewModel.fuel.use?.kmPerLitre).isNotNull()
            // 100 km/h for a minute.
            assertThat(viewModel.fuel.use!!.distanceKm).isWithin(0.05).of(1.67)
            viewModel.closePage()

            val next = open(SteadyCar())
            assertThat(next.fuel.needsEngineSize).isFalse()
            assertThat(next.fuel.settings.engineCc).isEqualTo(1_600)
            assertThat(next.fuel.isMeasuring).isTrue()
            next.closePage()
        }

    @Test
    fun `an impossible engine size is ignored`() =
        runTest(dispatcher) {
            val viewModel = open(SteadyCar())
            viewModel.fuel(FuelEvent.SetEngineSize(16))
            drive(seconds = 2)

            assertThat(viewModel.fuel.needsEngineSize).isTrue()
            assertThat(settings.saved).isEmpty()
        }

    /** The demo car answers like a real one here, so only its source tells them apart. */
    @Test
    fun `another car never gets an engine size that was not entered for it`() =
        runTest(dispatcher) {
            val demo = open(SteadyCar(), ConnectionSource.Demo)
            demo.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 2)
            demo.closePage()
            assertThat(open(SteadyCar()).fuel.needsEngineSize).isTrue()

            val fewerSensors = SteadyCar { if (it == "0140") "41 40 00 00 00 00" else null }
            assertThat(open(fewerSensors, ConnectionSource.Demo).fuel.needsEngineSize).isTrue()
        }

    @Test
    fun `the car is asked only while the page is open`() =
        runTest(dispatcher) {
            val car = SteadyCar()
            val viewModel = open(car)
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 10)
            viewModel.closePage()
            runCurrent()

            val before = car.asked.size
            val distance = viewModel.fuel.use!!.distanceKm
            drive(seconds = 60)
            assertThat(car.asked).hasSize(before)
            assertThat(viewModel.fuel.isMeasuring).isFalse()

            // What the car did meanwhile is unknown, so the trip goes on without it.
            viewModel.fuel(FuelEvent.SetActive(true))
            drive(seconds = 1)
            assertThat(viewModel.fuel.use!!.distanceKm).isWithin(0.05).of(distance)
            viewModel.closePage()
        }

    @Test
    fun `the average can be made to match the real consumption`() =
        runTest(dispatcher) {
            val viewModel = open(SteadyCar())
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 200)
            val calculated = viewModel.average
            val real = calculated / 1.25

            repeat(2) {
                viewModel.fuel(FuelEvent.Correct(real))
                assertThat(viewModel.average).isWithin(0.01).of(real)
                assertThat(viewModel.fuel.settings.correction).isWithin(0.001).of(1.25)
            }
            drive(seconds = 10)
            assertThat(viewModel.average).isWithin(0.01).of(real)
            assertThat(settings.saved.values.single()).isEqualTo(viewModel.fuel.settings)

            viewModel.fuel(FuelEvent.RemoveCorrection)
            assertThat(viewModel.average).isWithin(0.01).of(calculated)
            assertThat(viewModel.fuel.settings.isCorrected).isFalse()
            viewModel.closePage()
        }

    @Test
    fun `no correction from a short trip or an absurd number`() =
        runTest(dispatcher) {
            val car = SteadyCar()
            val viewModel = open(car)
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 60)
            car.kmh = 0
            drive(seconds = 2)
            assertThat(viewModel.fuel.canCorrect).isFalse()
            viewModel.fuel(FuelEvent.Correct(viewModel.average * 0.9))
            assertThat(viewModel.fuel.settings.isCorrected).isFalse()

            car.kmh = 100
            drive(seconds = 200)
            car.kmh = 0
            drive(seconds = 2)
            assertThat(viewModel.fuel.canCorrect).isTrue()
            assertThat(viewModel.fuel.correctionFor(viewModel.average * 0.9)).isNotNull()
            assertThat(viewModel.fuel.correctionFor(viewModel.average * 10)).isNull()
            viewModel.fuel(FuelEvent.Correct(viewModel.average * 10))
            assertThat(viewModel.fuel.settings.isCorrected).isFalse()
            viewModel.closePage()
        }

    @Test
    fun `another engine size starts over`() =
        runTest(dispatcher) {
            val viewModel = open(SteadyCar())
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 200)
            viewModel.fuel(FuelEvent.Correct(viewModel.average / 1.25))
            viewModel.fuel(FuelEvent.SetEngineSize(1_800))
            drive(seconds = 2)

            assertThat(viewModel.fuel.settings).isEqualTo(CarFuelSettings(engineCc = 1_800))
            assertThat(viewModel.fuel.use!!.distanceKm).isLessThan(0.1)
            assertThat(settings.saved.values.single()).isEqualTo(CarFuelSettings(engineCc = 1_800))
            viewModel.closePage()
        }

    @Test
    fun `a new trip starts at zero and keeps the settings`() =
        runTest(dispatcher) {
            val viewModel = open(SteadyCar())
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 60)
            viewModel.fuel(FuelEvent.ResetTrip)
            assertThat(viewModel.fuel.use).isNull()

            drive(seconds = 2)
            assertThat(viewModel.fuel.use!!.distanceKm).isLessThan(0.1)
            assertThat(viewModel.fuel.settings.engineCc).isEqualTo(1_600)
            viewModel.closePage()
        }

    @Test
    fun `the trip goes on after reconnecting to the same car`() =
        runTest(dispatcher) {
            val viewModel = open(SteadyCar())
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 60)
            val distance = viewModel.fuel.use!!.distanceKm
            viewModel.onEvent(MainEvent.Disconnect)
            viewModel.closePage()
            advanceUntilIdle()
            assertThat(viewModel.fuel).isEqualTo(FuelUiState())

            connect(viewModel)
            assertThat(viewModel.fuel.use!!.distanceKm).isWithin(0.1).of(distance)
            viewModel.closePage()
        }

    @Test
    fun `settings can't be changed while the car moves`() =
        runTest(dispatcher) {
            val car = SteadyCar()
            val viewModel = open(car)
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 5)
            assertThat(viewModel.fuel.canEdit).isFalse()

            car.kmh = 0
            drive(seconds = 2)
            assertThat(viewModel.fuel.canEdit).isTrue()
            assertThat(viewModel.fuel.use!!.kmPerLitre).isNull()
            assertThat(viewModel.fuel.use!!.litresPerHour).isGreaterThan(0.0)
            viewModel.closePage()
        }

    @Test
    fun `skipped answers are not shown as a current value, nor as a lost link`() =
        runTest(dispatcher) {
            val car = SteadyCar()
            val viewModel = open(car)
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 5)
            car.skipsSpeed = true
            drive(seconds = 5)
            assertThat(viewModel.fuel.isWaiting).isTrue()
            assertThat(viewModel.uiState.value.connection).isInstanceOf(ConnectionUi.Connected::class.java)

            car.skipsSpeed = false
            drive(seconds = 2)
            assertThat(viewModel.fuel.isWaiting).isFalse()
            viewModel.closePage()
        }

    @Test
    fun `a silent car is reported as lost`() =
        runTest(dispatcher) {
            val car = SteadyCar()
            val viewModel = open(car)
            viewModel.fuel(FuelEvent.SetEngineSize(1_600))
            drive(seconds = 5)
            car.isSilent = true
            advanceUntilIdle()

            assertThat(viewModel.uiState.value.connection).isEqualTo(ConnectionUi.Failed(ConnectFailure.LINK_LOST))
            assertThat(viewModel.fuel).isEqualTo(FuelUiState())
        }

    @Test
    fun `cars that can't be calculated say why`() =
        runTest(dispatcher) {
            val cases =
                listOf(
                    "0151" to "41 51 04" to FuelObstacle.DIESEL,
                    "0151" to "41 51 06" to FuelObstacle.OTHER_FUEL,
                    // Engine speed only.
                    "0100" to "41 00 00 10 00 00" to FuelObstacle.NO_SENSORS,
                )
            cases.forEach { (answer, obstacle) ->
                val viewModel = open(SteadyCar { if (it == answer.first) answer.second else null })
                assertThat(viewModel.fuel.support).isEqualTo(FuelSupport.Unavailable(obstacle))
                assertThat(viewModel.fuel.isMeasuring).isFalse()
            }
        }

    @Test
    fun `a trip is saved while it goes on, once, and continues after a reconnect`() =
        runTest(dispatcher) {
            val car = SteadyCar()
            val viewModel = open(car)
            viewModel.fuel(FuelEvent.SetEngineSize(1600))
            drive(seconds = 5)
            assertThat(trips).isEmpty()

            drive(seconds = 120)
            val first = trips.single()
            assertThat(first.km).isGreaterThan(1.0)
            assertThat(first.kmPerLitre).isGreaterThan(5.0)

            viewModel.onEvent(MainEvent.Disconnect)
            viewModel.fuel(FuelEvent.SetActive(false))
            runCurrent()
            connect(viewModel)
            drive(seconds = 60)
            viewModel.fuel(FuelEvent.SetActive(false))
            runCurrent()
            assertThat(trips.single().startedAt).isEqualTo(first.startedAt)
            assertThat(trips.single().km).isGreaterThan(first.km + 1)
        }

    @Test
    fun `a reset keeps the old trip, a new engine size discards the wrong one`() =
        runTest(dispatcher) {
            val viewModel = open(SteadyCar())
            viewModel.fuel(FuelEvent.SetEngineSize(1600))
            drive(seconds = 60)
            viewModel.fuel(FuelEvent.ResetTrip)
            drive(seconds = 60)
            assertThat(trips).hasSize(2)
            val kept = trips.last()

            viewModel.fuel(FuelEvent.SetEngineSize(2000))
            runCurrent()
            assertThat(trips).containsExactly(kept)
            viewModel.fuel(FuelEvent.SetActive(false))
        }

    @Test
    fun `a deleted trip does not come back while it goes on`() =
        runTest(dispatcher) {
            val viewModel = open(SteadyCar())
            viewModel.fuel(FuelEvent.SetEngineSize(1600))
            drive(seconds = 60)
            val item = HistoryItem.Trip(trips.single().startedAt)

            viewModel.onEvent(MainEvent.History(HistoryEvent.RequestDelete(item)))
            assertThat(trips).hasSize(1)
            viewModel.onEvent(MainEvent.History(HistoryEvent.ConfirmDelete))
            drive(seconds = 60)
            assertThat(trips).isEmpty()
            viewModel.fuel(FuelEvent.SetActive(false))
        }

    @Test
    fun `reconnecting without opening the page leaves the corrected trip alone`() =
        runTest(dispatcher) {
            val viewModel = open(SteadyCar())
            viewModel.fuel(FuelEvent.SetEngineSize(1600))
            drive(seconds = 200)
            viewModel.fuel(FuelEvent.Correct(realKmPerLitre = 12.0))
            viewModel.fuel(FuelEvent.SetActive(false))
            viewModel.onEvent(MainEvent.Disconnect)
            runCurrent()
            val saved = trips.single()
            assertThat(saved.kmPerLitre).isWithin(0.1).of(12.0)

            viewModel.onEvent(MainEvent.Connect(bluetooth))
            advanceUntilIdle()
            viewModel.onEvent(MainEvent.Disconnect)
            runCurrent()
            assertThat(trips).containsExactly(saved)
        }
}
