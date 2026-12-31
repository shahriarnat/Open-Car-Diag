package com.opencardiag.ui.history

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.opencardiag.R
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.data.CodeCheck
import com.opencardiag.data.CodeEvent
import com.opencardiag.data.HistoryCar
import com.opencardiag.data.SavedRecording
import com.opencardiag.data.SavedTrip
import com.opencardiag.ui.Dates
import com.opencardiag.ui.Hint
import com.opencardiag.ui.SectionCard
import com.opencardiag.ui.car.CarCatalog
import com.opencardiag.ui.fuel.figure
import com.opencardiag.ui.rememberDtcTexts
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

/** Entries shown before "Show all": the latest ones answer most questions. */
private const val FIRST_ENTRIES = 3

/** What was read and cleared earlier. Nothing until there is something to show. */
@Composable
fun CodeHistoryCard(
    checks: List<CodeCheck>,
    onEvent: (HistoryEvent) -> Unit,
) {
    if (checks.isEmpty()) return
    SectionCard(stringResource(R.string.code_history_title)) {
        ShortList(checks) { CheckEntry(it) }
        Hint(stringResource(R.string.history_hint))
        TextButton(onClick = { onEvent(HistoryEvent.RequestDelete(HistoryItem.AllChecks)) }) {
            Text(stringResource(R.string.history_delete), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
fun SavedTripsCard(
    trips: List<SavedTrip>,
    onEvent: (HistoryEvent) -> Unit,
) {
    if (trips.isEmpty()) return
    SectionCard(stringResource(R.string.trips_title)) {
        ShortList(trips) { TripEntry(it, onEvent) }
        Hint(stringResource(R.string.trips_hint))
    }
}

@Composable
fun RecordingsCard(
    recordings: List<SavedRecording>,
    onEvent: (HistoryEvent) -> Unit,
) {
    if (recordings.isEmpty()) return
    val locale = LocalConfiguration.current.locales[0]
    val context = LocalContext.current
    SectionCard(stringResource(R.string.recordings_title)) {
        ShortList(recordings) { file ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val date = Dates.formatDateTime(file.savedAtMillis, locale)
                val size = Formatter.formatShortFileSize(context, file.sizeBytes)
                Text(
                    stringResource(R.string.scan_file_line, date, size),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                IconButton(onClick = { onEvent(HistoryEvent.ShareRecording(file.name)) }) {
                    Icon(painterResource(R.drawable.ic_share), stringResource(R.string.recording_share))
                }
                IconButton(onClick = { onEvent(HistoryEvent.RequestDelete(HistoryItem.Recording(file.name))) }) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.recording_delete))
                }
            }
        }
        Hint(stringResource(R.string.recordings_hint))
    }
}

/** Asks before anything is deleted for good. */
@Composable
fun HistoryDeleteDialog(
    item: HistoryItem,
    onEvent: (HistoryEvent) -> Unit,
) {
    val title =
        when (item) {
            HistoryItem.AllChecks -> R.string.history_delete_title
            is HistoryItem.Trip -> R.string.trip_delete_title
            is HistoryItem.Recording -> R.string.recording_delete_title
        }
    AlertDialog(
        onDismissRequest = { onEvent(HistoryEvent.DismissDelete) },
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(R.string.delete_forever)) },
        confirmButton = {
            TextButton(onClick = { onEvent(HistoryEvent.ConfirmDelete) }) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(HistoryEvent.DismissDelete) }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun <T> ShortList(
    items: List<T>,
    entry: @Composable (T) -> Unit,
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = if (showAll) items else items.take(FIRST_ENTRIES)
    shown.forEachIndexed { i, item ->
        if (i > 0) HorizontalDivider()
        entry(item)
    }
    if (items.size > FIRST_ENTRIES) {
        TextButton(onClick = { showAll = !showAll }) {
            Text(stringResource(if (showAll) R.string.show_less else R.string.show_all))
        }
    }
}

@Composable
private fun CheckEntry(check: CodeCheck) {
    val locale = LocalConfiguration.current.locales[0]
    val last = Dates.formatDateTime(check.lastAt, locale)
    Column(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            if (check.times > 1) {
                stringResource(R.string.history_period, Dates.formatDateTime(check.firstAt, locale), last)
            } else {
                last
            },
            style = MaterialTheme.typography.labelLarge,
        )
        Hint(carName(check.car))
        if (check.event == CodeEvent.CLEARED) {
            Text(stringResource(R.string.history_cleared), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        check.milOn?.let { Hint(stringResource(if (it) R.string.mil_on else R.string.mil_off)) }
        CodeLines(R.string.stored_codes, check.stored)
        CodeLines(R.string.pending_codes, check.pending.orEmpty())
        CodeLines(R.string.permanent_codes, check.permanent.orEmpty())
        if (check.pending == null) Hint(notRead(R.string.pending_codes))
        if (check.permanentFailed) Hint(notRead(R.string.permanent_codes))
        val found = check.stored + check.pending.orEmpty() + check.permanent.orEmpty()
        if (found.isEmpty() && check.pending != null && !check.permanentFailed) {
            Text(stringResource(R.string.history_no_codes), style = MaterialTheme.typography.bodyMedium)
        }
        if (check.times > 1) Hint(stringResource(R.string.history_times, figure(check.times.toDouble(), digits = 0)))
    }
}

@Composable
private fun notRead(
    @StringRes kind: Int,
) = stringResource(R.string.codes_not_read, stringResource(kind))

@Composable
private fun CodeLines(
    @StringRes title: Int,
    codes: List<String>,
) {
    if (codes.isEmpty()) return
    val texts = rememberDtcTexts()
    Hint(stringResource(title))
    codes.forEach { code ->
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(code, style = MaterialTheme.typography.titleSmall)
            Text(texts.describe(DtcCode(code)), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun TripEntry(
    trip: SavedTrip,
    onEvent: (HistoryEvent) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(Dates.formatDateTime(trip.startedAt, locale), style = MaterialTheme.typography.labelLarge)
            Hint(carName(trip.car))
            val figures =
                listOf(
                    figure(trip.kmPerLitre, digits = 1) + " " + stringResource(R.string.unit_kmpl),
                    figure(trip.km, digits = 1) + " " + stringResource(R.string.unit_km),
                    figure(trip.litres, digits = 2) + " " + stringResource(R.string.unit_litre),
                )
            Text(figures.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        }
        IconButton(onClick = { onEvent(HistoryEvent.RequestDelete(HistoryItem.Trip(trip.startedAt))) }) {
            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.trip_delete))
        }
    }
}

@Composable
private fun carName(car: HistoryCar): String {
    val brand = car.brandId?.let(CarCatalog::brand)
    val model = brand?.models?.firstOrNull { it.id == car.modelId }
    return when {
        car.isDemo -> stringResource(R.string.history_demo)
        brand == null || model == null -> stringResource(R.string.history_car_unknown)
        else -> stringResource(R.string.car_brand_model, stringResource(brand.name), stringResource(model.name))
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HistoryPreview() {
    val car = HistoryCar("demo", isDemo = true)
    OcdTheme {
        Column {
            CodeHistoryCard(
                listOf(
                    CodeCheck(car, firstAt = 1_767_262_500_000, times = 3, pending = listOf("P0420"), milOn = false),
                    CodeCheck(car, firstAt = 1_767_200_000_000, event = CodeEvent.CLEARED),
                ),
                onEvent = {},
            )
            SavedTripsCard(listOf(SavedTrip(car, 1_767_262_500_000, 1_767_264_500_000, 12.3, 0.95)), onEvent = {})
        }
    }
}
