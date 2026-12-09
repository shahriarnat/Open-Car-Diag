package com.opencardiag.ui.services

import com.opencardiag.data.NumberInput

/**
 * The text of each form, checked. Error flags are only raised once the user tried to save ([showErrors]), so a form
 * doesn't open full of red.
 */
internal class VehicleDraft(
    name: String,
    year: String,
    monthly: String,
    odometer: String,
    isNew: Boolean,
    showErrors: Boolean,
) {
    val yearValue: Int? = year.ifBlank { null }?.let(NumberInput::parseInt)
    val monthlyKm: Int? = NumberInput.parseInt(monthly)
    val odometerKm: Int? = NumberInput.parseInt(odometer)

    private val nameMissing = name.isBlank()
    private val yearInvalid = year.isNotBlank() && yearValue == null
    private val odometerInvalid = isNew && odometerKm == null

    val valid = !nameMissing && !yearInvalid && !odometerInvalid && monthlyKm != null
    val nameError = showErrors && nameMissing
    val yearError = showErrors && yearInvalid
    val odometerError = showErrors && odometerInvalid
    val monthlyError = showErrors && monthlyKm == null
}

internal class RecordDraft(
    km: String,
    cost: String,
    customName: String,
    hasPlan: Boolean,
    showErrors: Boolean,
    nextKm: String = "",
) {
    val kmValue: Int? = km.ifBlank { null }?.let(NumberInput::parseInt)
    val costValue: Long? = cost.ifBlank { null }?.let(NumberInput::parseLong)
    val nextKmValue: Int? = nextKm.ifBlank { null }?.let(NumberInput::parseInt)

    private val kmInvalid = km.isNotBlank() && kmValue == null
    private val costInvalid = cost.isNotBlank() && costValue == null
    private val nameMissing = !hasPlan && customName.isBlank()
    private val nextKmInvalid = nextKm.isNotBlank() && nextKmValue == null

    /** The next service must lie ahead of the odometer reading of this one. */
    private val nextKmNotAhead = nextKmValue != null && kmValue != null && nextKmValue <= kmValue

    val valid = !kmInvalid && !costInvalid && !nameMissing && !nextKmInvalid && !nextKmNotAhead
    val kmError = showErrors && kmInvalid
    val costError = showErrors && costInvalid
    val nameError = showErrors && nameMissing
    val nextKmError = showErrors && nextKmInvalid
    val nextKmNotAheadError = showErrors && nextKmNotAhead
}

internal class PlanDraft(
    km: String,
    months: String,
    name: String,
    custom: Boolean,
    showErrors: Boolean,
) {
    val kmValue: Int? = km.ifBlank { null }?.let(NumberInput::parseInt)?.takeIf { it > 0 }
    val monthsValue: Int? = months.ifBlank { null }?.let(NumberInput::parseInt)?.takeIf { it > 0 }

    private val kmInvalid = km.isNotBlank() && kmValue == null
    private val monthsInvalid = months.isNotBlank() && monthsValue == null
    private val nameMissing = custom && name.isBlank()

    val valid = !kmInvalid && !monthsInvalid && !nameMissing
    val kmError = showErrors && kmInvalid
    val monthsError = showErrors && monthsInvalid
    val nameError = showErrors && nameMissing
}
