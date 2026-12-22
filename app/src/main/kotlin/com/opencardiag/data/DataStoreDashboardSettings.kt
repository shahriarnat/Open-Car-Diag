package com.opencardiag.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DataStoreDashboardSettings(
    private val dataStore: DataStore<Preferences>,
) : DashboardSettings {
    override val layout: Flow<DashboardLayout> =
        dataStore.data.map { prefs ->
            DashboardLayout(
                order = prefs[ORDER]?.split(SEPARATOR)?.filter { it.isNotEmpty() }.orEmpty(),
                hidden = prefs[HIDDEN].orEmpty(),
                extra = prefs[EXTRA].orEmpty(),
            )
        }

    override suspend fun save(layout: DashboardLayout) {
        dataStore.edit { prefs ->
            prefs[ORDER] = layout.order.joinToString(SEPARATOR)
            prefs[HIDDEN] = layout.hidden
            prefs[EXTRA] = layout.extra
        }
    }

    private companion object {
        // PID keys are snake_case, so a comma never appears inside one.
        const val SEPARATOR = ","
        val ORDER = stringPreferencesKey("tile_order")
        val HIDDEN = stringSetPreferencesKey("hidden_tiles")
        val EXTRA = stringSetPreferencesKey("extra_tiles")
    }
}
