package com.opencardiag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.opencardiag.R
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.MonitorReadiness
import com.opencardiag.core.obd.obd.ReadinessMonitor
import com.opencardiag.ui.theme.LocalStatusColors
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

@Composable
fun DtcContent(
    dtc: DtcUiState,
    showClearConfirm: Boolean,
    onEvent: (MainEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = rememberDtcTexts()

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = Spacing.maxContentWidth)
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Button(onClick = { onEvent(MainEvent.ReadDtcs) }, enabled = !dtc.loading) {
                    Text(stringResource(R.string.read_codes))
                }
                OutlinedButton(onClick = { onEvent(MainEvent.RequestClear) }, enabled = dtc.loaded && !dtc.loading) {
                    Text(stringResource(R.string.clear_codes))
                }
                OutlinedButton(onClick = { onEvent(MainEvent.ShareReport) }, enabled = dtc.loaded && !dtc.loading) {
                    Icon(
                        painterResource(R.drawable.ic_share),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Text(stringResource(R.string.report_share), modifier = Modifier.padding(start = Spacing.sm))
                }
            }

            when {
                dtc.loading -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.reading))
                    }
                }

                dtc.readFailed -> {
                    Text(stringResource(R.string.read_failed), color = MaterialTheme.colorScheme.error)
                }

                dtc.loaded -> {
                    StatusCard(milOn = dtc.milOn, hasCodes = dtc.stored.isNotEmpty())
                    VinRow(dtc.vin)
                    ReadinessCard(dtc.readiness, dtc.diesel)
                    CodeSection(stringResource(R.string.stored_codes), dtc.stored, texts)
                    if (dtc.stored.isEmpty()) Text(stringResource(R.string.no_stored_codes))
                    CodeSection(stringResource(R.string.pending_codes), dtc.pending, texts)
                    val permanentHint = stringResource(R.string.permanent_hint)
                    CodeSection(stringResource(R.string.permanent_codes), dtc.permanent, texts, hint = permanentHint)
                    dtc.freezeFrame?.let { FreezeFrameCard(it) }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { onEvent(MainEvent.DismissClear) },
            icon = { Icon(painterResource(R.drawable.ic_warning), contentDescription = null) },
            title = { Text(stringResource(R.string.clear_dialog_title)) },
            text = { Text(stringResource(R.string.clear_dialog_message)) },
            confirmButton = {
                TextButton(onClick = { onEvent(MainEvent.ConfirmClear) }) {
                    Text(stringResource(R.string.clear_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(MainEvent.DismissClear) }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** MIL status: color, icon and text together, never color alone. */
@Composable
private fun StatusCard(
    milOn: Boolean?,
    hasCodes: Boolean,
    modifier: Modifier = Modifier,
) {
    val fault = milOn ?: hasCodes
    val status = LocalStatusColors.current
    val colors =
        if (fault) {
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
        } else {
            CardDefaults.cardColors(containerColor = status.okContainer, contentColor = status.onOkContainer)
        }
    Card(modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, colors = colors) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(if (fault) R.drawable.ic_warning else R.drawable.ic_check_circle),
                contentDescription = null,
            )
            val text =
                when (milOn) {
                    true -> stringResource(R.string.mil_on)
                    false -> stringResource(R.string.mil_off)
                    null -> stringResource(if (hasCodes) R.string.stored_codes else R.string.no_stored_codes)
                }
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun VinRow(
    vin: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.semantics(mergeDescendants = true) {}) {
        Text(
            stringResource(R.string.vin_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(vin ?: stringResource(R.string.not_available), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun CodeSection(
    title: String,
    codes: List<DtcCode>,
    texts: DtcTexts,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    if (codes.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        codes.forEach { code -> CodeCard(code, texts.describe(code)) }
    }
}

@Composable
private fun CodeCard(
    code: DtcCode,
    description: String,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(code.value, style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(Labels.dtcSystem(code.system)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Readiness monitors: summary first, then one row per monitor with icon and text, never color alone. */
@Composable
private fun ReadinessCard(
    readiness: List<MonitorReadiness>,
    diesel: Boolean,
    modifier: Modifier = Modifier,
) {
    val incomplete = readiness.count { !it.complete }
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(stringResource(R.string.readiness_title), style = MaterialTheme.typography.titleMedium)
            val summary =
                when {
                    readiness.isEmpty() -> {
                        stringResource(R.string.readiness_none)
                    }

                    incomplete == 0 -> {
                        pluralStringResource(
                            R.plurals.readiness_all_complete,
                            readiness.size,
                            readiness.size,
                        )
                    }

                    else -> {
                        pluralStringResource(R.plurals.readiness_incomplete, incomplete, incomplete, readiness.size)
                    }
                }
            Text(summary, style = MaterialTheme.typography.bodyMedium)
            if (diesel) {
                Text(
                    stringResource(R.string.readiness_diesel),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            readiness.forEach { MonitorRow(it) }
        }
    }
}

@Composable
private fun MonitorRow(
    item: MonitorReadiness,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.tertiary
    Row(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (item.complete) R.drawable.ic_check_circle else R.drawable.ic_warning),
            contentDescription = null,
            tint = if (item.complete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Text(
            stringResource(Labels.monitor(item.monitor)),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(if (item.complete) R.string.readiness_complete else R.string.readiness_not_complete),
            style = MaterialTheme.typography.labelLarge,
            color = if (item.complete) MaterialTheme.colorScheme.onSurfaceVariant else accent,
        )
    }
}

/** Mode 02 snapshot: one label / value row per PID, with the cause code and a note that clearing erases it. */
@Composable
private fun FreezeFrameCard(
    frame: FreezeFrameUi,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val unknown = stringResource(R.string.value_unknown)
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(stringResource(R.string.freeze_frame_title), style = MaterialTheme.typography.titleMedium)
            frame.cause?.let {
                Text(
                    stringResource(R.string.freeze_frame_cause, it.value),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (frame.values.isEmpty()) Text(stringResource(R.string.freeze_frame_no_values))
            frame.values.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Text(
                        pidLabel(item.key),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        item.value?.let { Labels.formatValue(it, item.unit, locale) } ?: unknown,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        stringResource(Labels.unit(item.unit)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                stringResource(R.string.freeze_frame_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun DtcPreview() {
    OcdTheme {
        DtcContent(
            dtc =
                DtcUiState(
                    loaded = true,
                    stored = listOf(DtcCode("P0133"), DtcCode("P1171")),
                    milOn = true,
                    vin = "NAA99999999999999",
                    freezeFrame =
                        FreezeFrameUi(
                            cause = DtcCode("P0133"),
                            values =
                                listOf(
                                    LiveItem("engine_rpm", "rpm", 2350.0),
                                    LiveItem("coolant_temp", "°C", 95.0),
                                    LiveItem("vehicle_speed", "km/h", 62.0),
                                ),
                        ),
                    readiness =
                        listOf(
                            MonitorReadiness(ReadinessMonitor.MISFIRE, complete = true),
                            MonitorReadiness(ReadinessMonitor.CATALYST, complete = true),
                            MonitorReadiness(ReadinessMonitor.EVAPORATIVE_SYSTEM, complete = false),
                        ),
                ),
            showClearConfirm = false,
            onEvent = {},
        )
    }
}
