package com.opencardiag.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.opencardiag.R
import com.opencardiag.data.AppLanguage
import com.opencardiag.data.ThemeMode
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

@Composable
fun SettingsContent(
    state: SettingsUiState,
    onEvent: (SettingsEvent) -> Unit,
    language: AppLanguage,
    notificationsBlocked: Boolean,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = Spacing.maxContentWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            AppearanceSection(state, onEvent)
            LanguageSection(language, actions.onLanguage)
            RemindersSection(state.remindersEnabled, notificationsBlocked, actions)
            CurrencySection(state.currency, onCurrency = { onEvent(SettingsEvent.SetCurrency(it)) })
            BackupSection(state.busy, actions)
            ContactSection(actions)
            Text(
                stringResource(R.string.settings_offline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.sm),
            )
        }
    }
}

@Composable
internal fun SettingsCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun AppearanceSection(
    state: SettingsUiState,
    onEvent: (SettingsEvent) -> Unit,
) {
    SettingsCard(stringResource(R.string.settings_appearance)) {
        Text(stringResource(R.string.theme_mode), style = MaterialTheme.typography.labelLarge)
        val modes =
            listOf(
                ThemeMode.SYSTEM to R.string.theme_system,
                ThemeMode.LIGHT to R.string.theme_light,
                ThemeMode.DARK to R.string.theme_dark,
            )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, (mode, label) ->
                SegmentedButton(
                    selected = state.appearance.mode == mode,
                    onClick = { onEvent(SettingsEvent.SetMode(mode)) },
                    shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                ) { Text(stringResource(label)) }
            }
        }
        Text(
            stringResource(R.string.theme_palette),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = Spacing.sm),
        )
        PalettePicker(state.appearance.palette, onPick = { onEvent(SettingsEvent.SetPalette(it)) })
    }
}

@Composable
private fun RemindersSection(
    enabled: Boolean,
    blocked: Boolean,
    actions: SettingsActions,
) {
    SettingsCard(stringResource(R.string.settings_reminders)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = enabled, onValueChange = actions.onReminders, role = Role.Switch)
                    .padding(vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.reminders_switch), modifier = Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = null, modifier = Modifier.padding(start = Spacing.md))
        }
        Text(
            stringResource(R.string.reminders_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (blocked) NotificationsBlocked(actions.onOpenNotificationSettings)
    }
}

@Composable
internal fun NotificationsBlocked(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
        )
        Text(
            stringResource(R.string.reminders_blocked),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f).padding(horizontal = Spacing.sm),
        )
        TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.open_settings)) }
    }
}

@Composable
private fun CurrencySection(
    currency: String?,
    onCurrency: (String) -> Unit,
) {
    SettingsCard(stringResource(R.string.settings_currency)) {
        val default = stringResource(R.string.currency_default)
        var text by rememberSaveable(currency) { mutableStateOf(currency ?: default) }
        val save = { onCurrency(if (text.trim() == default) "" else text) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_CURRENCY_LENGTH) },
                singleLine = true,
                supportingText = { Text(stringResource(R.string.currency_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = save,
                enabled = text.trim() != (currency ?: default),
                modifier = Modifier.padding(start = Spacing.sm),
            ) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
private fun BackupSection(
    busy: Boolean,
    actions: SettingsActions,
) {
    SettingsCard(stringResource(R.string.settings_backup)) {
        Text(
            stringResource(R.string.backup_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.padding(top = Spacing.xs)) {
            Button(onClick = actions.onExport, enabled = !busy) { Text(stringResource(R.string.backup_export)) }
            OutlinedButton(onClick = actions.onImport, enabled = !busy) { Text(stringResource(R.string.backup_import)) }
        }
        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ContactSection(actions: SettingsActions) {
    SettingsCard(stringResource(R.string.settings_contact)) {
        Text(
            stringResource(R.string.contact_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // An address is always left-to-right, whatever the app language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                Contact.EMAIL,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.padding(top = Spacing.xs)) {
            Button(onClick = actions.onEmail) { Text(stringResource(R.string.contact_email_send)) }
            OutlinedButton(onClick = actions.onCopyEmail) { Text(stringResource(R.string.contact_email_copy)) }
        }
    }
}

private const val MAX_CURRENCY_LENGTH = 16

@PreviewLightDark
@Composable
private fun SettingsPreview() {
    OcdTheme {
        SettingsContent(
            state = SettingsUiState(remindersEnabled = true, vehicleCount = 2),
            onEvent = {},
            language = AppLanguage.PERSIAN,
            notificationsBlocked = true,
            actions = SettingsActions(),
            modifier = Modifier.widthIn(min = 360.dp),
        )
    }
}
