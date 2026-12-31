package com.opencardiag

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.opencardiag.data.LanguageSettings
import com.opencardiag.data.ThemeMode
import com.opencardiag.reminders.ServiceReminderWorker
import com.opencardiag.ui.AppRoot
import com.opencardiag.ui.MainViewModel
import com.opencardiag.ui.Section
import com.opencardiag.ui.services.ServicesViewModel
import com.opencardiag.ui.settings.SettingsViewModel
import com.opencardiag.ui.theme.OcdTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** A section asked for by the launching intent (a service reminder opens Services). */
    private val requestedSection = MutableStateFlow<Section?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageSettings.localize(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        takeSection(intent)
        val app = application as OcdApplication
        val factory =
            viewModelFactory {
                initializer {
                    MainViewModel(
                        transportFactory = app.transportFactory,
                        dashboardSettings = app.dashboardSettings,
                        logStore = app.logStore,
                        reportStore = app.reportStore,
                        scanDependencies = app.scanDependencies,
                        fuelSettings = app.fuelSettings,
                        historyDependencies = app.historyDependencies,
                        externalScope = app.applicationScope,
                        clock = SystemClock::elapsedRealtime,
                    )
                }
                initializer { ServicesViewModel(app.garage, onGarageChanged = { ServiceReminderWorker.checkNow(app) }) }
                initializer { SettingsViewModel(app.settings, app.garage, app.documents) }
            }
        setContent {
            val requested by requestedSection.collectAsStateWithLifecycle()
            // Nothing is drawn until the stored theme is known (a few ms), so the screen never flashes another colour.
            val appearance by app.settings.appearance.collectAsStateWithLifecycle(initialValue = null)
            val chosen = appearance ?: return@setContent
            val dark =
                when (chosen.mode) {
                    ThemeMode.SYSTEM -> isSystemInDarkTheme()
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                }
            // System bar icons follow the app's light/dark choice, not only the phone's.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            OcdTheme(darkTheme = dark, palette = chosen.palette) {
                AppRoot(
                    mainViewModel = viewModel(factory = factory),
                    servicesViewModel = viewModel(factory = factory),
                    settingsViewModel = viewModel(factory = factory),
                    requestedSection = requested,
                    onSectionShown = { requestedSection.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeSection(intent)
    }

    /** Reads the section once; the extra is removed so a later recreation doesn't jump there again. */
    private fun takeSection(intent: Intent?) {
        val name = intent?.getStringExtra(EXTRA_SECTION) ?: return
        intent.removeExtra(EXTRA_SECTION)
        requestedSection.value = Section.entries.find { it.name == name }
    }

    companion object {
        const val EXTRA_SECTION = "com.opencardiag.extra.SECTION"
    }
}
