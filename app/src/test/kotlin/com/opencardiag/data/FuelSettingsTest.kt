package com.opencardiag.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FuelSettingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `every kind of car has its own settings`() =
        runTest {
            val file = folder.root.resolve("settings.preferences_pb")
            val settings = DataStoreFuelSettings(PreferenceDataStoreFactory.create(scope = backgroundScope) { file })
            assertThat(settings.load("a")).isEqualTo(CarFuelSettings(engineCc = null, correction = 1.0))

            settings.save("a", CarFuelSettings(engineCc = 1_600, correction = 1.25))
            settings.save("b", CarFuelSettings(engineCc = null, correction = 0.9))

            assertThat(settings.load("a")).isEqualTo(CarFuelSettings(engineCc = 1_600, correction = 1.25))
            assertThat(settings.load("b")).isEqualTo(CarFuelSettings(engineCc = null, correction = 0.9))

            settings.save("a", CarFuelSettings())
            assertThat(settings.load("a").engineCc).isNull()
        }
}
