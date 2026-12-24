package com.opencardiag.ui.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opencardiag.R
import com.opencardiag.data.NumberInput
import com.opencardiag.garage.ServicePlan
import com.opencardiag.garage.ServiceType
import com.opencardiag.garage.Vehicle
import com.opencardiag.ui.FormDialog
import com.opencardiag.ui.NumberField
import com.opencardiag.ui.theme.Spacing

@Composable
internal fun VehicleDialog(
    vehicle: Vehicle?,
    onEvent: (ServicesEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val formats = rememberFormats()
    var name by rememberSaveable { mutableStateOf(vehicle?.name.orEmpty()) }
    var model by rememberSaveable { mutableStateOf(vehicle?.model.orEmpty()) }
    var year by rememberSaveable { mutableStateOf(vehicle?.year?.let(formats::plain).orEmpty()) }
    var plate by rememberSaveable { mutableStateOf(vehicle?.plate.orEmpty()) }
    val initialMonthly = vehicle?.monthlyKmEstimate ?: Vehicle.DEFAULT_MONTHLY_KM
    var monthly by rememberSaveable { mutableStateOf(formats.plain(initialMonthly)) }
    var odometer by rememberSaveable { mutableStateOf("") }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val draft = VehicleDraft(name, year, monthly, odometer, isNew = vehicle == null, showErrors = showErrors)
    val required = stringResource(R.string.field_required)
    val number = stringResource(R.string.field_number)

    FormDialog(
        title = stringResource(if (vehicle == null) R.string.vehicle_add else R.string.vehicle_edit),
        onDismiss = onDismiss,
        onSave = {
            val monthlyKm = draft.monthlyKm
            if (!draft.valid || monthlyKm == null) {
                showErrors = true
            } else {
                val input = VehicleInput(name, model, draft.yearValue, plate, monthlyKm, draft.odometerKm ?: 0)
                onEvent(ServicesEvent.SaveVehicle(vehicle?.id, input))
            }
        },
        onDelete = vehicle?.let { { onEvent(ServicesEvent.Open(Editor.ConfirmDeleteVehicle(it))) } },
        deleteLabel = R.string.vehicle_delete,
    ) {
        TextInput(
            name,
            { name = it },
            stringResource(R.string.vehicle_name),
            error = required.takeIf { draft.nameError },
        )
        TextInput(model, { model = it }, stringResource(R.string.vehicle_model))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            val yearLabel = stringResource(R.string.vehicle_year)
            NumberField(year, { year = it }, yearLabel, Modifier.weight(1f), number.takeIf { draft.yearError })
            TextInput(plate, { plate = it }, stringResource(R.string.vehicle_plate), Modifier.weight(1f))
        }
        if (vehicle == null) {
            val odometerMessage = if (odometer.isBlank()) required else number
            NumberField(
                odometer,
                { odometer = it },
                stringResource(R.string.vehicle_odometer),
                error = odometerMessage.takeIf { draft.odometerError },
            )
        }
        NumberField(
            monthly,
            { monthly = it },
            stringResource(R.string.vehicle_monthly_km),
            error = number.takeIf { draft.monthlyError },
        )
        Text(
            stringResource(R.string.vehicle_monthly_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun RecordDialog(
    editor: Editor.RecordForm,
    state: ServicesUiState,
    readingError: String?,
    onEvent: (ServicesEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val formats = rememberFormats()
    val record = editor.record
    val plans = state.dues.map { it.plan } + state.paused
    var planId by rememberSaveable { mutableStateOf(record.planId) }
    var customName by rememberSaveable { mutableStateOf(record.customName.orEmpty()) }
    var day by rememberSaveable { mutableLongStateOf(record.epochDay) }
    var km by rememberSaveable { mutableStateOf(record.odometerKm?.let(formats::plain).orEmpty()) }
    var nextKm by rememberSaveable { mutableStateOf(record.nextKm?.let(formats::plain).orEmpty()) }
    var cost by rememberSaveable { mutableStateOf(record.cost?.let(formats::number).orEmpty()) }
    var shop by rememberSaveable { mutableStateOf(record.shop) }
    var note by rememberSaveable { mutableStateOf(record.note) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val plan = plans.find { it.id == planId }
    val draft = RecordDraft(km, cost, customName, hasPlan = plan != null, showErrors = showErrors, nextKm = nextKm)
    val number = stringResource(R.string.field_number)

    FormDialog(
        title = stringResource(if (editor.isNew) R.string.record_add else R.string.record_edit),
        onDismiss = onDismiss,
        onSave = {
            if (!draft.valid) {
                showErrors = true
            } else {
                // A plan's own name for a custom plan; the typed one for one-off work; none for standard services.
                val ownName = if (plan?.type == ServiceType.CUSTOM) plan.customName else customName.trim()
                val saved =
                    record.copy(
                        type = plan?.type ?: ServiceType.CUSTOM,
                        planId = plan?.id,
                        customName = ownName.takeIf { plan == null || plan.type == ServiceType.CUSTOM },
                        epochDay = day,
                        odometerKm = draft.kmValue,
                        nextKm = draft.nextKmValue,
                        cost = draft.costValue,
                        shop = shop.trim(),
                        note = note.trim(),
                    )
                onEvent(ServicesEvent.SaveRecord(saved))
            }
        },
        onDelete = if (editor.isNew) null else ({ onEvent(ServicesEvent.Open(Editor.ConfirmDeleteRecord(record))) }),
    ) {
        ServicePicker(plans = plans, selected = plan, onPick = { planId = it?.id })
        if (plan == null) {
            TextInput(
                customName,
                { customName = it },
                stringResource(R.string.plan_name),
                error = stringResource(R.string.field_required).takeIf { draft.nameError },
            )
        }
        DayPickerField(day, { day = it }, stringResource(R.string.record_date), maxEpochDay = state.today)
        val kmMessage = number.takeIf { draft.kmError } ?: readingError
        NumberField(km, { km = it }, stringResource(R.string.record_km), error = kmMessage)
        NextKmField(
            nextKm,
            { nextKm = it },
            draft,
            suggested =
                plan?.intervalKm?.let { i ->
                    draft.kmValue?.let { it + i }
                },
        )
        NumberField(
            cost,
            { cost = it },
            "${stringResource(R.string.record_cost)} (${currencyLabel(state.currency)})",
            error = number.takeIf { draft.costError },
        )
        TextInput(shop, { shop = it }, stringResource(R.string.record_shop))
        TextInput(note, { note = it }, stringResource(R.string.record_note), singleLine = false)
    }
}

/**
 * The odometer at which the service is due next, as written on the workshop's sticker. Left empty, the plan's interval
 * counts from this service: [suggested] shows the result.
 */
@Composable
private fun NextKmField(
    value: String,
    onValueChange: (String) -> Unit,
    draft: RecordDraft,
    suggested: Int?,
) {
    val formats = rememberFormats()
    val error =
        when {
            draft.nextKmError -> stringResource(R.string.field_number)
            draft.nextKmNotAheadError -> stringResource(R.string.next_km_not_ahead)
            else -> null
        }
    NumberField(value, onValueChange, stringResource(R.string.record_next_km), error = error)
    Text(
        suggested?.let { stringResource(R.string.record_next_km_auto, formats.number(it)) }
            ?: stringResource(R.string.record_next_km_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Picks one of the car's plans, or one-off work (null). */
@Composable
private fun ServicePicker(
    plans: List<ServicePlan>,
    selected: ServicePlan?,
    onPick: (ServicePlan?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val oneOff = stringResource(R.string.svc_custom)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(stringResource(R.string.record_service), style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    ServiceBadge(selected?.type ?: ServiceType.CUSTOM, size = 28.dp)
                    Text(selected?.let { planName(it) } ?: oneOff, modifier = Modifier.weight(1f))
                }
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                modifier = Modifier.heightIn(max = 400.dp),
            ) {
                (plans + listOf(null)).forEach { choice ->
                    DropdownMenuItem(
                        leadingIcon = { ServiceBadge(choice?.type ?: ServiceType.CUSTOM, size = 32.dp) },
                        text = { Text(choice?.let { planName(it) } ?: oneOff) },
                        onClick = {
                            open = false
                            onPick(choice)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun PlanDialog(
    editor: Editor.PlanForm,
    onEvent: (ServicesEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val formats = rememberFormats()
    val plan = editor.plan
    val custom = plan.type == ServiceType.CUSTOM
    var name by rememberSaveable { mutableStateOf(plan.customName.orEmpty()) }
    var km by rememberSaveable { mutableStateOf(plan.intervalKm?.let(formats::plain).orEmpty()) }
    var months by rememberSaveable { mutableStateOf(plan.intervalMonths?.let(formats::plain).orEmpty()) }
    var enabled by rememberSaveable { mutableStateOf(plan.enabled) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val draft = PlanDraft(km, months, name, custom, showErrors)
    val number = stringResource(R.string.field_number)
    val title = if (custom && editor.isNew) R.string.plan_add else R.string.plan_edit

    FormDialog(
        title = stringResource(title),
        onDismiss = onDismiss,
        onSave = {
            if (!draft.valid) {
                showErrors = true
            } else {
                val saved =
                    plan.copy(
                        customName = name.trim().takeIf { custom },
                        intervalKm = draft.kmValue,
                        intervalMonths = draft.monthsValue,
                        enabled = enabled,
                    )
                onEvent(ServicesEvent.SavePlan(saved))
            }
        },
        // Standard services are switched off instead; only the user's own can go.
        onDelete = ({ onEvent(ServicesEvent.DeletePlan(plan.id)) }).takeIf { custom && !editor.isNew },
        deleteLabel = R.string.plan_delete,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            ServiceBadge(plan.type)
            if (!custom) Text(planName(plan), style = MaterialTheme.typography.titleMedium)
        }
        if (custom) {
            TextInput(
                name,
                { name = it },
                stringResource(R.string.plan_name),
                error = stringResource(R.string.field_required).takeIf { draft.nameError },
            )
        }
        NumberField(km, { km = it }, stringResource(R.string.plan_every_km), error = number.takeIf { draft.kmError })
        val monthsLabel = stringResource(R.string.plan_every_months)
        NumberField(months, { months = it }, monthsLabel, error = number.takeIf { draft.monthsError })
        Text(
            stringResource(R.string.plan_interval_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { role = Role.Switch },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.plan_tracked), modifier = Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = { enabled = it })
        }
    }
}

@Composable
internal fun ReadingDialog(
    editor: Editor.ReadingForm,
    today: Long,
    readingError: String?,
    onEvent: (ServicesEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val formats = rememberFormats()
    var km by rememberSaveable { mutableStateOf(editor.suggestedKm?.let(formats::plain).orEmpty()) }
    var day by rememberSaveable { mutableLongStateOf(today) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val kmValue = NumberInput.parseInt(km)
    FormDialog(
        title = stringResource(R.string.odometer_title),
        onDismiss = onDismiss,
        onSave = {
            when (kmValue) {
                null -> showErrors = true
                else -> onEvent(ServicesEvent.AddReading(editor.vehicleId, day, kmValue))
            }
        },
    ) {
        val numberError = stringResource(R.string.field_number).takeIf { showErrors && kmValue == null }
        NumberField(km, { km = it }, stringResource(R.string.record_km), error = numberError ?: readingError)
        DayPickerField(day, { day = it }, stringResource(R.string.record_date), maxEpochDay = today)
    }
}
