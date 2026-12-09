package com.opencardiag.ui.services

import com.google.common.truth.Truth.assertThat
import com.opencardiag.garage.GarageRepository
import com.opencardiag.garage.ServiceRecord
import com.opencardiag.garage.ServiceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val TODAY = 20_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ServicesViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private var changes = 0

    private fun TestScope.viewModel(): ServicesViewModel {
        val garage = GarageRepository(File(folder.root, "garage.json"), StandardTestDispatcher(testScheduler))
        return ServicesViewModel(garage, today = { TODAY }, onGarageChanged = { changes++ })
    }

    @Test
    fun `reminders are checked after every saved change, not after a refused one`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            advanceUntilIdle()
            viewModel.onEvent(ServicesEvent.SaveVehicle(null, pride))
            advanceUntilIdle()
            assertThat(changes).isEqualTo(1)
            val carId =
                viewModel.uiState.value.selected
                    ?.id ?: error("no car")

            viewModel.onEvent(ServicesEvent.AddReading(carId, TODAY, 119_000))
            advanceUntilIdle()
            assertThat(changes).isEqualTo(1)

            viewModel.onEvent(ServicesEvent.AddReading(carId, TODAY + 1, 121_000))
            advanceUntilIdle()
            assertThat(changes).isEqualTo(2)
        }

    private val pride = VehicleInput("Pride", "131", 1398, "", monthlyKm = 1_500, odometerKm = 120_000)

    @Test
    fun `shows loading until the garage is read, then the empty garage`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            assertThat(viewModel.uiState.value.loading).isTrue()
            advanceUntilIdle()
            val state = viewModel.uiState.value
            assertThat(state.loading).isFalse()
            assertThat(state.selected).isNull()
        }

    @Test
    fun `adding a car selects it and lists its service plan`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            advanceUntilIdle()
            viewModel.onEvent(ServicesEvent.Open(Editor.VehicleForm(null)))
            viewModel.onEvent(ServicesEvent.SaveVehicle(null, pride))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertThat(state.selected?.name).isEqualTo("Pride")
            assertThat(state.editor).isNull()
            assertThat(state.message).isEqualTo(ServicesMessage.SAVED)
            assertThat(state.currentKm).isEqualTo(120_000)
            assertThat(state.dues.map { it.plan.type }).contains(ServiceType.ENGINE_OIL)
            assertThat(state.dues.none { it.fromHistory }).isTrue()
        }

    @Test
    fun `a refused odometer value keeps the dialog open and says why`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            advanceUntilIdle()
            viewModel.onEvent(ServicesEvent.SaveVehicle(null, pride))
            advanceUntilIdle()
            val carId =
                viewModel.uiState.value.selected!!
                    .id

            val form = Editor.ReadingForm(carId, 120_000)
            viewModel.onEvent(ServicesEvent.Open(form))
            viewModel.onEvent(ServicesEvent.AddReading(carId, TODAY, 119_000))
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.editor).isEqualTo(form)
            assertThat(viewModel.uiState.value.message).isEqualTo(ServicesMessage.READING_TOO_LOW)

            viewModel.onEvent(ServicesEvent.CloseEditor)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.message).isNull()
        }

    @Test
    fun `recording a service resets its plan and adds up the costs`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            advanceUntilIdle()
            viewModel.onEvent(ServicesEvent.SaveVehicle(null, pride))
            advanceUntilIdle()
            val state = viewModel.uiState.value
            val oil = state.dues.first { it.plan.type == ServiceType.ENGINE_OIL }.plan
            val car = state.selected!!.id

            viewModel.onEvent(
                ServicesEvent.SaveRecord(
                    ServiceRecord("", car, oil.type, oil.id, epochDay = TODAY, odometerKm = 120_000, cost = 1_800_000),
                ),
            )
            viewModel.onEvent(
                ServicesEvent.SaveRecord(
                    ServiceRecord("", car, ServiceType.CUSTOM, customName = "Wash", epochDay = TODAY, cost = 200_000),
                ),
            )
            advanceUntilIdle()

            val after = viewModel.uiState.value
            assertThat(after.history).hasSize(2)
            assertThat(after.totalCost).isEqualTo(2_000_000)
            val oilDue = after.dues.first { it.plan.id == oil.id }
            assertThat(oilDue.fromHistory).isTrue()
            assertThat(oilDue.kmLeft).isEqualTo(5_000)
        }
}
