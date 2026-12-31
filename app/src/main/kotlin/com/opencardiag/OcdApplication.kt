package com.opencardiag

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.opencardiag.data.AndroidTransportFactory
import com.opencardiag.data.AppSettings
import com.opencardiag.data.ContentDocumentStore
import com.opencardiag.data.DashboardSettings
import com.opencardiag.data.DataStoreAppSettings
import com.opencardiag.data.DataStoreDashboardSettings
import com.opencardiag.data.DataStoreFuelSettings
import com.opencardiag.data.DataStoreScanSettings
import com.opencardiag.data.DocumentStore
import com.opencardiag.data.FileCaptureStore
import com.opencardiag.data.FileHistoryStore
import com.opencardiag.data.FileLogStore
import com.opencardiag.data.FileRecordingStore
import com.opencardiag.data.FuelSettings
import com.opencardiag.data.LanguageSettings
import com.opencardiag.data.LogStore
import com.opencardiag.data.TransportFactory
import com.opencardiag.garage.GarageRepository
import com.opencardiag.reminders.ServiceReminderWorker
import com.opencardiag.report.PdfReportStore
import com.opencardiag.report.ReportStore
import com.opencardiag.ui.history.HistoryDependencies
import com.opencardiag.ui.scan.ScanDependencies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File

/** The one DataStore for app settings; a second instance on the same file would corrupt it. */
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * Manual dependency container. Small enough not to need Hilt yet; switch when there are more than a handful of
 * dependencies or a second screen-level ViewModel.
 */
class OcdApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        LanguageSettings.initialize(this)
        // Keeps the daily service check in step with the setting, including after an app update.
        applicationScope.launch {
            settings.remindersEnabled.distinctUntilChanged().collect {
                ServiceReminderWorker.sync(
                    this@OcdApplication,
                    it,
                )
            }
        }
    }

    val settings: AppSettings by lazy { DataStoreAppSettings(settingsDataStore) }

    val documents: DocumentStore by lazy { ContentDocumentStore(contentResolver, Dispatchers.IO) }

    /** Work that must finish even when a screen goes away, such as closing the Bluetooth socket. */
    val applicationScope: CoroutineScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    val transportFactory: TransportFactory by lazy { AndroidTransportFactory(this, Dispatchers.IO) }

    val dashboardSettings: DashboardSettings by lazy { DataStoreDashboardSettings(settingsDataStore) }

    val logStore: LogStore by lazy { FileLogStore(this, Dispatchers.IO) }

    val reportStore: ReportStore by lazy { PdfReportStore(this, Dispatchers.IO) }

    val scanDependencies: ScanDependencies by lazy {
        ScanDependencies(
            store = FileCaptureStore.create(this, Dispatchers.IO),
            settings = DataStoreScanSettings(settingsDataStore),
            appVersion = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
        )
    }

    val fuelSettings: FuelSettings by lazy { DataStoreFuelSettings(settingsDataStore) }

    /** The only instance for the history file. */
    val historyDependencies: HistoryDependencies by lazy {
        HistoryDependencies(
            history = FileHistoryStore(File(filesDir, "history/history.json"), Dispatchers.IO),
            recordings = FileRecordingStore.create(this, Dispatchers.IO),
        )
    }

    /** The only instance for the garage file; in app files, not the cache, which the system may clear. */
    val garage: GarageRepository by lazy { GarageRepository(File(filesDir, "garage/garage.json"), Dispatchers.IO) }
}
