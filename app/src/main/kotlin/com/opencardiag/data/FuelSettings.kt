package com.opencardiag.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.first

/**
 * What the user told the app about a car's fuel use.
 *
 * @param engineCc engine size; null until entered. Never guessed: a wrong size makes every figure wrong.
 * @param correction multiplies the calculated fuel, from a comparison with the real consumption.
 */
data class CarFuelSettings(
    val engineCc: Int? = null,
    val correction: Double = NO_CORRECTION,
) {
    val isCorrected: Boolean get() = correction != NO_CORRECTION

    companion object {
        const val NO_CORRECTION = 1.0
    }
}

/** Kept per kind of car, so another car never silently gets the wrong engine size. */
interface FuelSettings {
    /** @param car a fingerprint that identifies the kind of car, never one particular car or owner. */
    suspend fun load(car: String): CarFuelSettings

    suspend fun save(
        car: String,
        settings: CarFuelSettings,
    )
}

class DataStoreFuelSettings(
    private val dataStore: DataStore<Preferences>,
) : FuelSettings {
    override suspend fun load(car: String): CarFuelSettings {
        val stored = dataStore.data.first()
        return CarFuelSettings(
            engineCc = stored[engineKey(car)],
            correction = stored[correctionKey(car)] ?: CarFuelSettings.NO_CORRECTION,
        )
    }

    override suspend fun save(
        car: String,
        settings: CarFuelSettings,
    ) {
        dataStore.edit { stored ->
            if (settings.engineCc == null) stored -= engineKey(car) else stored[engineKey(car)] = settings.engineCc
            stored[correctionKey(car)] = settings.correction
        }
    }

    private fun engineKey(car: String) = intPreferencesKey("fuel_engine_cc:$car")

    private fun correctionKey(car: String) = doublePreferencesKey("fuel_correction:$car")
}
