package com.opencardiag.ui.scan

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import com.opencardiag.R
import com.opencardiag.core.obd.capture.CaptureSummary
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.FuelControl
import com.opencardiag.core.obd.obd.MonitorTest
import com.opencardiag.core.obd.obd.PerformanceRatio
import com.opencardiag.core.obd.obd.PidValue
import com.opencardiag.ui.Hint
import com.opencardiag.ui.Labels
import com.opencardiag.ui.SectionCard
import com.opencardiag.ui.UnreadCodes
import com.opencardiag.ui.pidLabel
import com.opencardiag.ui.rememberDtcTexts
import com.opencardiag.ui.theme.Spacing

/** What one scan found, most useful first. Sections the car had nothing for are left out. */
@Composable
internal fun ScanResultCards(
    result: ScanResult,
    onShare: (String) -> Unit,
) {
    val summary = result.summary
    InfoCard(result, onShare)
    CodesCard(summary)
    if (summary.tests.isNotEmpty()) TestsCard(summary.tests)
    val ratios =
        summary.performance
            ?.ratios
            .orEmpty()
            .filter { it.conditions > 0 }
    if (ratios.isNotEmpty()) PerformanceCard(ratios)
    if (summary.values.isNotEmpty()) ValuesCard(summary.values)
    if (summary.undecoded.isNotEmpty()) {
        SectionCard(stringResource(R.string.scan_unknown_title, summary.undecoded.size)) {
            Hint(stringResource(R.string.scan_unknown_hint))
        }
    }
}

@Composable
private fun InfoCard(
    result: ScanResult,
    onShare: (String) -> Unit,
) {
    val summary = result.summary
    SectionCard(stringResource(R.string.scan_result_title)) {
        if (!result.complete) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_info), contentDescription = null)
                Text(stringResource(R.string.scan_incomplete), style = MaterialTheme.typography.bodyMedium)
            }
        }
        summary.vin?.let { ValueRow(stringResource(R.string.vin_label), Labels.isolate(it)) }
        summary.ecu?.let { TextRow(R.string.scan_ecu_model, listOf(it.displayName)) }
        if (summary.ecuNames.isNotEmpty()) TextRow(R.string.scan_ecu_name, summary.ecuNames)
        if (summary.calibrationIds.isNotEmpty()) TextRow(R.string.scan_calibration, summary.calibrationIds)
        if (summary.calibrationNumbers.isNotEmpty()) TextRow(R.string.scan_cvn, summary.calibrationNumbers)
        summary.obdStandard?.let { TextRow(R.string.scan_standard, listOf(it)) }
        summary.fuelType?.let { ValueRow(stringResource(R.string.scan_fuel), stringResource(Labels.fuel(it))) }
        summary.fuelControl?.let {
            ValueRow(stringResource(R.string.scan_fuel_control), stringResource(it.label))
        }
        val locale = LocalConfiguration.current.locales[0]
        ValueRow(
            stringResource(R.string.scan_units),
            Labels.formatValue(result.controlUnits.toDouble(), "count", locale),
        )
        result.fileName?.let { name ->
            Button(onClick = { onShare(name) }) {
                Icon(
                    painterResource(R.drawable.ic_share),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Text(stringResource(R.string.scan_share), modifier = Modifier.padding(start = Spacing.sm))
            }
        }
    }
}

@get:StringRes
private val FuelControl.label: Int
    get() =
        when (this) {
            FuelControl.OPEN_COLD -> R.string.fuel_control_open_cold
            FuelControl.CLOSED -> R.string.fuel_control_closed
            FuelControl.OPEN_DRIVING -> R.string.fuel_control_open_driving
            FuelControl.OPEN_FAULT -> R.string.fuel_control_open_fault
            FuelControl.CLOSED_FAULT -> R.string.fuel_control_closed_fault
        }

@Composable
private fun TextRow(
    label: Int,
    values: List<String>,
) = ValueRow(stringResource(label), values.joinToString("\n") { Labels.isolate(it) })

/** Label at the start, value at the end; read as one item by TalkBack. */
@Composable
private fun ValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyLarge)
        if (unit != null) {
            Text(
                unit,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CodesCard(summary: CaptureSummary) {
    SectionCard(stringResource(R.string.scan_step_codes)) {
        val groups =
            listOf(
                R.string.stored_codes to summary.stored,
                R.string.pending_codes to summary.pending - summary.stored.toSet(),
                R.string.permanent_codes to summary.permanent,
            )
        UnreadCodes(summary.failed)
        if (summary.failed.isEmpty() && groups.all { it.second.isEmpty() }) {
            Text(stringResource(R.string.scan_no_codes), style = MaterialTheme.typography.bodyMedium)
        }
        groups.filter { it.second.isNotEmpty() }.forEach { (title, codes) -> CodeGroup(title, codes) }
    }
}

@Composable
private fun CodeGroup(
    title: Int,
    codes: List<DtcCode>,
) {
    val texts = rememberDtcTexts()
    Text(
        stringResource(title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    codes.forEach { code ->
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(code.value, style = MaterialTheme.typography.titleSmall)
            Text(texts.describe(code), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun TestsCard(tests: List<MonitorTest>) {
    SectionCard(stringResource(R.string.scan_tests_title)) {
        Hint(stringResource(R.string.scan_tests_hint))
        // Failed ones first: they are why someone looks here.
        tests.sortedBy { it.passed }.forEach { TestRow(it) }
    }
}

@Composable
internal fun TestRow(test: MonitorTest) {
    val locale = LocalConfiguration.current.locales[0]
    val format = { value: Double -> Labels.formatTestValue(value, locale) }
    val subject = stringResource(Labels.testSubject(test.subject))
    val number = test.testId.toString(HEX).uppercase()
    val position = test.position
    val name = if (position == null) subject else "$subject ${Labels.isolate(position)}"
    // Older cars number their own tests only once: "Manufacturer test 2, test 2" would say it twice.
    val title =
        if (position == number) name else stringResource(R.string.scan_test_name, name, Labels.isolate(number))
    val unit = test.unit?.let { " " + stringResource(Labels.unit(it)) }.orEmpty()
    val min = test.min?.let(format)
    val max = test.max?.let(format)
    val limits =
        when {
            min != null && max != null -> stringResource(R.string.scan_test_range, min, max)
            min != null -> stringResource(R.string.scan_test_min, min)
            max != null -> stringResource(R.string.scan_test_max, max)
            else -> null
        }
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (test.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        Icon(
            painterResource(if (test.passed) R.drawable.ic_check_circle else R.drawable.ic_warning),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Hint(listOfNotNull(format(test.value) + unit, limits).joinToString(" · "))
        }
        Text(
            stringResource(if (test.passed) R.string.scan_test_passed else R.string.scan_test_failed),
            style = MaterialTheme.typography.labelLarge,
            color = color,
        )
    }
}

/** Test numbers are written in hexadecimal in every workshop manual. */
private const val HEX = 16

@Composable
private fun PerformanceCard(ratios: List<PerformanceRatio>) {
    SectionCard(stringResource(R.string.scan_performance_title)) {
        Hint(stringResource(R.string.scan_performance_hint))
        ratios.forEach { ratio ->
            val monitor = stringResource(Labels.monitor(ratio.monitor))
            ValueRow(
                label = ratio.bank?.let { "$monitor ${Labels.isolate("B$it")}" } ?: monitor,
                value = stringResource(R.string.scan_performance_value, ratio.completions, ratio.conditions),
            )
        }
    }
}

@Composable
private fun ValuesCard(values: List<PidValue>) {
    val locale = LocalConfiguration.current.locales[0]
    SectionCard(stringResource(R.string.scan_values_title)) {
        values.forEach { (definition, value) ->
            ValueRow(
                label = pidLabel(definition.key),
                value = Labels.formatValue(value, definition.unit, locale),
                unit = stringResource(Labels.unit(definition.unit)),
            )
        }
    }
}
