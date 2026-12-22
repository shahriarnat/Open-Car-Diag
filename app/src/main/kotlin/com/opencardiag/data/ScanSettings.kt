package com.opencardiag.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * @param auto scan a car automatically the first time it is connected.
 * @param makerData also read the manufacturer's own data blocks.
 */
data class ScanOptions(
    val auto: Boolean = true,
    val makerData: Boolean = true,
)

/** The scan switches, and which cars were already scanned automatically. */
interface ScanSettings {
    val options: Flow<ScanOptions>

    suspend fun save(options: ScanOptions)

    /** @param car a fingerprint that identifies the kind of car, never one particular car or owner. */
    suspend fun isScanned(car: String): Boolean

    suspend fun markScanned(car: String)
}

class DataStoreScanSettings(
    private val dataStore: DataStore<Preferences>,
) : ScanSettings {
    override val options: Flow<ScanOptions> =
        dataStore.data.map { ScanOptions(auto = it[AUTO] ?: true, makerData = it[MAKER_DATA] ?: true) }

    override suspend fun save(options: ScanOptions) {
        dataStore.edit {
            it[AUTO] = options.auto
            it[MAKER_DATA] = options.makerData
        }
    }

    override suspend fun isScanned(car: String): Boolean = car in dataStore.data.first()[SCANNED].orEmpty()

    override suspend fun markScanned(car: String) {
        dataStore.edit { it[SCANNED] = it[SCANNED].orEmpty() + car }
    }

    private companion object {
        val AUTO = booleanPreferencesKey("scan_auto")
        val MAKER_DATA = booleanPreferencesKey("scan_maker_data")
        val SCANNED = stringSetPreferencesKey("scanned_cars")
    }
}
