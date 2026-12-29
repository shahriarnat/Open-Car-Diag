package com.opencardiag.ui.scan

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.opencardiag.R
import com.opencardiag.core.obd.capture.CodeChange
import com.opencardiag.core.obd.capture.ComparedCode
import com.opencardiag.core.obd.capture.ComparisonWarning
import com.opencardiag.core.obd.capture.ScanComparison
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.data.SavedCapture
import com.opencardiag.ui.Dates
import com.opencardiag.ui.Hint
import com.opencardiag.ui.SectionCard
import com.opencardiag.ui.rememberDtcTexts
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing
import java.time.DateTimeException
import java.time.Instant

/** What changed between two scans, for example before and after a repair. */
@Composable
internal fun ScanComparisonCard(
    comparison: ScanComparison,
    onClose: () -> Unit,
) {
    SectionCard(stringResource(R.string.compare_title)) {
        Hint(stringResource(R.string.history_period, date(comparison.olderAt), date(comparison.newerAt)))
        comparison.warnings.forEach { Warning(stringResource(it.label)) }
        if (comparison.codes.isEmpty() && ComparisonWarning.CODES_NOT_READ !in comparison.warnings) {
            Text(stringResource(R.string.compare_no_codes), style = MaterialTheme.typography.bodyMedium)
        }
        comparison.codes.groupBy { it.change }.forEach { (change, codes) -> ChangeGroup(change, codes) }
        if (comparison.tests.isNotEmpty()) {
            Heading(R.string.compare_tests)
            comparison.tests.forEach { TestRow(it) }
        }
        TextButton(onClick = onClose) { Text(stringResource(R.string.compare_close)) }
    }
}

/** The saved scans as a choice of two. */
@Composable
internal fun ScanPicker(
    saved: List<SavedCapture>,
    picked: List<String>,
    onEvent: (ScanEvent) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    Text(stringResource(R.string.compare_pick), style = MaterialTheme.typography.bodyMedium)
    saved.forEach { file ->
        val isPicked = file.name in picked
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(isPicked, role = Role.Checkbox) { onEvent(ScanEvent.Pick(file.name)) }
                    .minimumInteractiveComponentSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = isPicked, onCheckedChange = null)
            Text(
                Dates.formatDateTime(file.savedAtMillis, locale),
                modifier = Modifier.weight(1f).padding(start = Spacing.md),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    TextButton(onClick = { onEvent(ScanEvent.SetPicking(false)) }) { Text(stringResource(R.string.cancel)) }
}

@Composable
private fun date(iso: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return try {
        Dates.formatDateTime(Instant.parse(iso).toEpochMilli(), locale)
    } catch (ignored: DateTimeException) {
        // The file was edited by hand; its own text is still the best there is.
        iso
    }
}

@Composable
private fun Heading(
    @StringRes text: Int,
) = Text(
    stringResource(text),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.semantics { heading() },
)

@Composable
private fun Warning(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ChangeGroup(
    change: CodeChange,
    codes: List<ComparedCode>,
) {
    val texts = rememberDtcTexts()
    Heading(change.label)
    codes.forEach { (code) ->
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(code.value, style = MaterialTheme.typography.titleSmall)
            Text(texts.describe(code), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@get:StringRes
private val CodeChange.label: Int
    get() =
        when (this) {
            CodeChange.NEW -> R.string.compare_new
            CodeChange.CONFIRMED -> R.string.compare_confirmed
            CodeChange.STILL_THERE -> R.string.compare_still_there
            CodeChange.GONE -> R.string.compare_gone
            CodeChange.UNCERTAIN -> R.string.compare_uncertain
        }

@get:StringRes
private val ComparisonWarning.label: Int
    get() =
        when (this) {
            ComparisonWarning.DIFFERENT_CAR -> R.string.compare_warn_car
            ComparisonWarning.DIFFERENT_SOFTWARE -> R.string.compare_warn_software
            ComparisonWarning.DIFFERENT_PROTOCOL -> R.string.compare_warn_protocol
            ComparisonWarning.INCOMPLETE -> R.string.compare_warn_incomplete
            ComparisonWarning.CODES_NOT_READ -> R.string.compare_warn_codes
        }

@PreviewLightDark
@Composable
private fun ComparisonPreview() {
    OcdTheme {
        ScanComparisonCard(
            ScanComparison(
                olderAt = "2026-01-01T10:00:00Z",
                newerAt = "2026-01-05T10:00:00Z",
                codes =
                    listOf(
                        ComparedCode(DtcCode("P0301"), CodeChange.NEW),
                        ComparedCode(DtcCode("P0420"), CodeChange.STILL_THERE),
                    ),
                tests = emptyList(),
                warnings = listOf(ComparisonWarning.INCOMPLETE),
            ),
            onClose = {},
        )
    }
}
