package com.opencardiag.ui.services

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opencardiag.garage.GarageRepository
import com.opencardiag.garage.ReadingProblem
import com.opencardiag.garage.Vehicle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate

/** The Services section: cars, their service plans and history. Independent of the diagnostics connection. */
class ServicesViewModel(
    private val garage: GarageRepository,
    /** Today in the phone's own time zone; a date from millis in UTC would be a day off after local midnight. */
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    /** Called after every saved change, so a service that just became due is announced now, not next morning. */
    private val onGarageChanged: () -> Unit = {},
) : ViewModel() {
    private data class Local(
        val loaded: Boolean = false,
        val selectedId: String? = null,
        val editor: Editor? = null,
        val message: ServicesMessage? = null,
    )

    private val local = MutableStateFlow(Local())

    val uiState: StateFlow<ServicesUiState> =
        combine(garage.data, local) { data, l ->
            if (!l.loaded) {
                ServicesUiState(loading = true)
            } else {
                ServicesUiState.from(data, l.selectedId, l.editor, l.message, today())
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ServicesUiState(loading = true))

    init {
        viewModelScope.launch {
            garage.load()
            local.update { it.copy(loaded = true) }
        }
    }

    fun onEvent(event: ServicesEvent) {
        when (event) {
            is ServicesEvent.SelectVehicle -> local.update { it.copy(selectedId = event.vehicleId) }
            is ServicesEvent.Open -> local.update { it.copy(editor = event.editor) }
            ServicesEvent.CloseEditor -> local.update { it.copy(editor = null, message = null) }
            ServicesEvent.MessageShown -> local.update { it.copy(message = null) }
            is ServicesEvent.SaveVehicle -> save { saveVehicle(event.vehicleId, event.input) }
            is ServicesEvent.DeleteVehicle -> save { garage.deleteVehicle(event.vehicleId).let { null } }
            is ServicesEvent.SaveRecord -> save { garage.saveRecord(event.record) }
            is ServicesEvent.DeleteRecord -> save { garage.deleteRecord(event.recordId).let { null } }
            is ServicesEvent.SavePlan -> save { garage.savePlan(event.plan).let { null } }
            is ServicesEvent.DeletePlan -> save { garage.deletePlan(event.planId).let { null } }
            is ServicesEvent.AddReading -> save { garage.addReading(event.vehicleId, event.epochDay, event.km) }
        }
    }

    private suspend fun saveVehicle(
        vehicleId: String?,
        input: VehicleInput,
    ): ReadingProblem? {
        val existing =
            garage.data.value.vehicles
                .find { it.id == vehicleId }
        if (existing == null) {
            val id =
                garage.addVehicle(
                    name = input.name,
                    odometerKm = input.odometerKm,
                    today = today(),
                    model = input.model,
                    year = input.year,
                    plate = input.plate,
                    monthlyKmEstimate = input.monthlyKm,
                )
            local.update { it.copy(selectedId = id) }
        } else {
            garage.updateVehicle(existing.edited(input))
        }
        return null
    }

    /** Runs a change; closes the dialog on success, keeps it open and explains when a reading was refused. */
    private fun save(change: suspend () -> ReadingProblem?) {
        viewModelScope.launch {
            val problem =
                try {
                    change()
                } catch (ignored: IOException) {
                    local.update { it.copy(message = ServicesMessage.SAVE_FAILED) }
                    return@launch
                }
            val message =
                when (problem) {
                    null -> ServicesMessage.SAVED
                    ReadingProblem.LOWER_THAN_BEFORE, ReadingProblem.NEGATIVE -> ServicesMessage.READING_TOO_LOW
                    ReadingProblem.HIGHER_THAN_AFTER -> ServicesMessage.READING_TOO_HIGH
                }
            local.update { it.copy(editor = if (problem == null) null else it.editor, message = message) }
            if (problem == null) onGarageChanged()
        }
    }
}

private fun Vehicle.edited(input: VehicleInput) =
    copy(
        name = input.name.trim(),
        model = input.model.trim(),
        year = input.year,
        plate = input.plate.trim(),
        monthlyKmEstimate = input.monthlyKm,
    )
