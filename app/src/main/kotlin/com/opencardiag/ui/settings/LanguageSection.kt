package com.opencardiag.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.opencardiag.R
import com.opencardiag.data.AppLanguage

@Composable
internal fun LanguageSection(
    language: AppLanguage,
    onLanguage: (AppLanguage) -> Unit,
) {
    SettingsCard(stringResource(R.string.settings_language)) {
        LanguageDropdown(language, onLanguage)
    }
}

/** Each language is written in its own script, so it can be found whatever language the app is in now. */
private fun languageLabel(language: AppLanguage): Int =
    when (language) {
        AppLanguage.SYSTEM -> R.string.language_system
        AppLanguage.PERSIAN -> R.string.language_fa
        AppLanguage.ENGLISH -> R.string.language_en
        AppLanguage.CHINESE -> R.string.language_zh
        AppLanguage.FRENCH -> R.string.language_fr
        AppLanguage.GERMAN -> R.string.language_de
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageDropdown(
    language: AppLanguage,
    onLanguage: (AppLanguage) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = stringResource(languageLabel(language)),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(stringResource(R.string.settings_language)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.exposedDropdownSize(),
        ) {
            AppLanguage.entries.forEach { option ->
                val selected = option == language
                DropdownMenuItem(
                    text = { Text(stringResource(languageLabel(option))) },
                    onClick = {
                        expanded = false
                        if (!selected) onLanguage(option)
                    },
                    trailingIcon =
                        if (selected) {
                            { Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null) }
                        } else {
                            null
                        },
                    modifier = Modifier.semantics { this.selected = selected },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}
