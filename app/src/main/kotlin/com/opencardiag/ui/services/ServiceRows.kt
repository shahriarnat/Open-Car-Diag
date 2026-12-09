package com.opencardiag.ui.services

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.opencardiag.R
import com.opencardiag.garage.DueStatus
import com.opencardiag.garage.GarageData
import com.opencardiag.garage.OdometerReading
import com.opencardiag.garage.ServiceDue
import com.opencardiag.garage.ServicePlan
import com.opencardiag.garage.ServiceRecord
import com.opencardiag.garage.ServiceType
import com.opencardiag.garage.Vehicle
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DAYS_PER_MONTH = 30.4

@Composable
internal fun CriticalBanner(
    state: ServicesUiState,
    onEvent: (ServicesEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
    ) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_warning), contentDescription = null)
                val count = state.critical.size
                Text(
                    pluralStringResource(R.plurals.critical_title, count, rememberFormats().number(count)),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            state.critical.forEach { reminder ->
                val status = stringResource(statusLabel(reminder.due.status))
                TextButton(onClick = { onEvent(ServicesEvent.SelectVehicle(reminder.vehicle.id)) }) {
                    Text(
                        stringResource(
                            R.string.critical_item,
                            "${planName(reminder.due.plan)} (${reminder.vehicle.name})",
                            status,
                        ),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

@Composable
internal fun VehicleCard(
    state: ServicesUiState,
    vehicle: Vehicle,
    onEvent: (ServicesEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val formats = rememberFormats()
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(vehicle.name, style = MaterialTheme.typography.titleLarge)
            val details =
                listOfNotNull(
                    vehicle.model.ifBlank { null },
                    vehicle.year?.let(formats::plain),
                    vehicle.plate.ifBlank { null },
                )
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.currentKm?.let {
                Text(
                    stringResource(R.string.odometer_now, formats.number(it)),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            state.usage?.let { usage ->
                val monthly = formats.number((usage.kmPerDay * DAYS_PER_MONTH).roundToInt())
                Text(
                    stringResource(if (usage.measured) R.string.usage_measured else R.string.usage_estimated, monthly),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier.padding(top = Spacing.sm),
            ) {
                Button(onClick = { onEvent(ServicesEvent.Open(Editor.ReadingForm(vehicle.id, state.currentKm))) }) {
                    Text(stringResource(R.string.odometer_update))
                }
                OutlinedButton(onClick = { onEvent(ServicesEvent.Open(Editor.VehicleForm(vehicle))) }) {
                    Text(stringResource(R.string.vehicle_edit))
                }
            }
        }
    }
}

fun statusLabel(status: DueStatus): Int =
    when (status) {
        DueStatus.OK -> R.string.status_ok
        DueStatus.SOON -> R.string.status_soon
        DueStatus.OVERDUE -> R.string.status_overdue
    }

/**
 * Status is told by icon and words too, never by colour alone. A service with nothing recorded is not called "on
 * track": its schedule is only a guess from when the car was added, so it asks to be recorded instead.
 */
@Composable
private fun StatusTag(
    due: ServiceDue,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val unknown = due.lastDone == null && due.status == DueStatus.OK
    val (icon, color) =
        when {
            unknown -> R.drawable.ic_priority_high to scheme.error
            due.status == DueStatus.OK -> R.drawable.ic_check_circle to scheme.primary
            due.status == DueStatus.SOON -> R.drawable.ic_schedule to scheme.tertiary
            else -> R.drawable.ic_warning to scheme.error
        }
    val label = if (unknown) R.string.status_not_recorded else statusLabel(due.status)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
internal fun DueRow(
    due: ServiceDue,
    onOpen: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formats = rememberFormats()
    OutlinedCard(onClick = onOpen, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceBadge(due.plan.type)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(planName(due.plan), style = MaterialTheme.typography.titleSmall)
                StatusTag(due)
                Text(
                    dueSummary(due, formats),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val last = due.lastDone
                if (last == null) {
                    Text(
                        stringResource(R.string.never_recorded),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    val day = formats.day(last.epochDay)
                    Text(
                        last.odometerKm?.let { stringResource(R.string.last_done_km, day, formats.number(it)) }
                            ?: stringResource(R.string.last_done, day),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OutlinedButton(onClick = onDone, contentPadding = ButtonDefaults.TextButtonContentPadding) {
                Text(stringResource(R.string.mark_done))
            }
        }
    }
}

@Composable
private fun dueSummary(
    due: ServiceDue,
    formats: Formats,
): String {
    val parts = mutableListOf<String>()
    due.daysLeft?.let { days ->
        parts +=
            when {
                days > 0 -> pluralStringResource(R.plurals.days_left, days.toInt(), formats.number(days))
                days < 0 -> pluralStringResource(R.plurals.days_late, abs(days).toInt(), formats.number(abs(days)))
                else -> stringResource(R.string.due_today)
            }
    }
    due.kmLeft?.let { km ->
        parts +=
            if (km >= 0) {
                stringResource(R.string.km_left, formats.number(km))
            } else {
                stringResource(R.string.km_over, formats.number(-km))
            }
    }
    due.dueKm?.let { parts += stringResource(R.string.due_at_km, formats.number(it)) }
    due.dueDay?.let { parts += stringResource(R.string.due_on, formats.day(it)) }
    return parts.joinToString(" · ")
}

@Composable
internal fun PausedRow(
    plan: ServicePlan,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(onClick = onOpen, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceBadge(plan.type, size = 36.dp)
            Text(
                planName(plan),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun TotalCost(
    state: ServicesUiState,
    modifier: Modifier = Modifier,
) {
    val amount =
        stringResource(
            R.string.amount_with_currency,
            rememberFormats().number(state.totalCost),
            currencyLabel(state.currency),
        )
    Text(stringResource(R.string.total_cost, amount), style = MaterialTheme.typography.titleSmall, modifier = modifier)
}

@Composable
internal fun RecordRow(
    record: ServiceRecord,
    name: String,
    currency: String?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formats = rememberFormats()
    OutlinedCard(onClick = onOpen, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceBadge(record.type, size = 40.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                val line =
                    listOfNotNull(
                        formats.day(record.epochDay),
                        record.odometerKm?.let { "${formats.number(it)} ${stringResource(R.string.unit_km)}" },
                        record.shop.ifBlank { null },
                    ).joinToString(" · ")
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (record.note.isNotBlank()) {
                    Text(record.note, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
            record.cost?.let {
                Text(
                    stringResource(R.string.amount_with_currency, formats.number(it), currencyLabel(currency)),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
