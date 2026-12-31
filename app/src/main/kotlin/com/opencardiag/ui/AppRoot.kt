package com.opencardiag.ui

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opencardiag.R
import com.opencardiag.ui.scan.KeepScreenOn
import com.opencardiag.ui.services.ServicesContent
import com.opencardiag.ui.services.ServicesEvent
import com.opencardiag.ui.services.ServicesMessage
import com.opencardiag.ui.services.ServicesViewModel
import com.opencardiag.ui.settings.NotificationsBlocked
import com.opencardiag.ui.settings.ReminderControl
import com.opencardiag.ui.settings.ReminderPrompt
import com.opencardiag.ui.settings.SettingsEvent
import com.opencardiag.ui.settings.SettingsRoute
import com.opencardiag.ui.settings.SettingsViewModel
import com.opencardiag.ui.settings.notificationSettingsIntent
import com.opencardiag.ui.settings.rememberReminderControl
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** From this width (landscape phones, tablets) the sections move to a side rail, leaving more height for data. */
private val RailMinWidth = 600.dp

@Composable
fun AppRoot(
    mainViewModel: MainViewModel,
    servicesViewModel: ServicesViewModel,
    settingsViewModel: SettingsViewModel,
    /** A section asked for from outside, such as a reminder notification; consumed once shown. */
    requestedSection: Section?,
    onSectionShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var section by rememberSaveable { mutableStateOf(Section.DIAGNOSTICS) }
    LaunchedEffect(requestedSection) {
        if (requestedSection != null) {
            section = requestedSection
            onSectionShown()
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val services by servicesViewModel.uiState.collectAsStateWithLifecycle()
    ServicesSnackbar(services.message, snackbarHostState, onShown = {
        servicesViewModel.onEvent(ServicesEvent.MessageShown)
    })
    val settings by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val reminders = rememberReminderControl { settingsViewModel.onEvent(SettingsEvent.SetReminders(it)) }
    val context = LocalContext.current
    // Here, not on the scan's own tab: an automatic scan starts while the live values are showing.
    val keepScreenOn by remember(mainViewModel) {
        mainViewModel.uiState.map { it.scan.isRunning || it.fuel.isMeasuring || it.recording.isRecording }
    }.collectAsStateWithLifecycle(initialValue = false)
    KeepScreenOn(keepScreenOn)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useRail = maxWidth >= RailMinWidth
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets =
                if (useRail) {
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom,
                    )
                } else {
                    WindowInsets(0)
                },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        Section.entries.forEach { item ->
                            NavigationBarItem(
                                selected = section == item,
                                onClick = { section = item },
                                icon = { Icon(painterResource(item.icon), contentDescription = null) },
                                label = { Text(stringResource(item.label)) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Row(modifier = Modifier.padding(padding)) {
                // In the right-to-left layout the rail sits on the right, where reading starts.
                if (useRail) {
                    NavigationRail {
                        Section.entries.forEach { item ->
                            NavigationRailItem(
                                selected = section == item,
                                onClick = { section = item },
                                icon = { Icon(painterResource(item.icon), contentDescription = null) },
                                label = { Text(stringResource(item.label)) },
                            )
                        }
                    }
                }
                val content = Modifier.weight(1f)
                when (section) {
                    Section.DIAGNOSTICS -> {
                        OcdApp(mainViewModel, snackbarHostState, content)
                    }

                    Section.SERVICES -> {
                        Scaffold(modifier = content, contentWindowInsets = SectionInsets) { inner ->
                            ServicesContent(
                                services,
                                servicesViewModel::onEvent,
                                Modifier.padding(inner),
                                notice = reminderNotice(settings.remindersEnabled, reminders, context),
                            )
                        }
                    }

                    Section.SETTINGS -> {
                        Scaffold(modifier = content, contentWindowInsets = SectionInsets) { inner ->
                            SettingsRoute(settingsViewModel, reminders, snackbarHostState, Modifier.padding(inner))
                        }
                    }
                }
            }
        }
    }
}

/** Offers reminders while they are off; once on, warns only if notifications are blocked. */
private fun reminderNotice(
    enabled: Boolean,
    reminders: ReminderControl,
    context: Context,
): (@Composable () -> Unit)? =
    when {
        !enabled -> {
            { ReminderPrompt(onTurnOn = { reminders.toggle(true) }) }
        }

        reminders.blocked -> {
            { NotificationsBlocked(onOpenSettings = { context.startActivity(notificationSettingsIntent(context)) }) }
        }

        else -> {
            null
        }
    }

/** Short confirmations; refused odometer values are explained inside their dialog instead. */
@Composable
private fun ServicesSnackbar(
    message: ServicesMessage?,
    hostState: SnackbarHostState,
    onShown: () -> Unit,
) {
    val text =
        when (message) {
            ServicesMessage.SAVED -> stringResource(R.string.saved)
            ServicesMessage.SAVE_FAILED -> stringResource(R.string.save_failed)
            else -> null
        }
    // Shown in its own scope: marking the message shown changes this effect's key, which would cancel it mid-show.
    val scope = rememberCoroutineScope()
    LaunchedEffect(text) {
        if (text != null) {
            scope.launch { hostState.showSnackbar(text) }
            onShown()
        }
    }
}
