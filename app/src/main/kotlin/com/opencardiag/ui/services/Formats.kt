package com.opencardiag.ui.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.opencardiag.R
import com.opencardiag.ui.Dates
import com.opencardiag.ui.theme.Spacing
import java.text.NumberFormat
import java.util.Locale

/** Number and date formatting in the app language: Persian digits and the Jalali calendar for Persian. */
class Formats(
    val locale: Locale,
) {
    private val grouped = NumberFormat.getIntegerInstance(locale)
    private val plain = NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false }

    fun number(value: Long): String = grouped.format(value)

    fun number(value: Int): String = grouped.format(value.toLong())

    /** Years and days: no thousands separator. */
    fun plain(value: Int): String = plain.format(value.toLong())

    fun day(epochDay: Long): String = Dates.formatDay(epochDay, locale)
}

@Composable
fun rememberFormats(): Formats {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) { Formats(locale) }
}

/** The currency label after costs: the user's choice, or the app language's default. */
@Composable
fun currencyLabel(currency: String?): String = currency ?: stringResource(R.string.currency_default)

@Composable
fun TextInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * Day, month and year in the app calendar: Persian users pick a Jalali date (Azar 1405), not a Gregorian one.
 * [epochDay] stays timezone free.
 */
@Composable
fun DayPickerField(
    epochDay: Long,
    onChange: (Long) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    maxEpochDay: Long? = null,
) {
    val formats = rememberFormats()
    val locale = formats.locale
    val date = remember(epochDay, locale) { Dates.split(epochDay, locale) }
    val months = remember(locale) { Dates.monthNames(locale) }
    val days = remember(date.year, date.month, locale) { Dates.daysInMonth(date.year, date.month, locale) }
    val maxYear = maxEpochDay?.let { Dates.split(it, locale).year } ?: (date.year + 1)
    val change = { next: Dates.Ymd ->
        val day = Dates.join(next, locale)
        onChange(maxEpochDay?.let { minOf(day, it) } ?: day)
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Choice(
                label = stringResource(R.string.date_day),
                current = formats.plain(date.day),
                options = (1..days).map { it to formats.plain(it) },
                onPick = { change(date.copy(day = it)) },
                modifier = Modifier.weight(1f),
            )
            Choice(
                label = stringResource(R.string.date_month),
                current = months[date.month],
                options = months.indices.map { it to months[it] },
                onPick = { change(date.copy(month = it)) },
                modifier = Modifier.weight(2f),
            )
            Choice(
                label = stringResource(R.string.date_year),
                current = formats.plain(date.year),
                options = (maxYear downTo maxYear - YEARS_BACK).map { it to formats.plain(it) },
                onPick = { change(date.copy(year = it)) },
                modifier = Modifier.weight(1.4f),
            )
        }
    }
}

private const val YEARS_BACK = 40

@Composable
private fun Choice(
    label: String,
    current: String,
    options: List<Pair<Int, String>>,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$label: $current" },
            // The day button is narrow; the default 24 dp padding left no room for two digits.
            contentPadding = PaddingValues(horizontal = Spacing.xs),
        ) {
            Text(current, maxLines = 1, softWrap = false)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        open = false
                        onPick(value)
                    },
                )
            }
        }
    }
}
