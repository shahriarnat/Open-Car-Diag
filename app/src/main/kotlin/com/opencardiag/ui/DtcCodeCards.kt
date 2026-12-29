package com.opencardiag.ui

import android.content.res.Resources
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.opencardiag.R
import com.opencardiag.core.obd.obd.DtcAdvice
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.core.obd.obd.DtcKind
import com.opencardiag.core.obd.obd.DtcUrgency
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing

/** The words for [DtcAdvice], by enum name. */
private class AdviceTexts(
    private val resources: Resources,
) {
    val urgencies = table(R.array.dtc_urgencies)
    val cautions = table(R.array.dtc_cautions)
    val causes = table(R.array.dtc_causes)
    val checks = table(R.array.dtc_checks)

    private fun table(
        @ArrayRes id: Int,
    ) = Labels.parseKeyedItems(resources.getStringArray(id))
}

/** The codes of one kind, each with its meaning, urgency, causes and solutions. Nothing when there are none. */
@Composable
internal fun CodeSection(
    title: String,
    codes: List<DtcCode>,
    texts: DtcTexts,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    if (codes.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (hint != null) Hint(hint)
        codes.forEach { code -> CodeCard(code, texts.describe(code)) }
    }
}

/** "Not read" must never look like "no codes". Nothing when every kind was read. */
@Composable
internal fun UnreadCodes(kinds: Set<DtcKind>) {
    if (kinds.isEmpty()) return
    val names = kinds.map { stringResource(it.title) }.joinToString(" · ")
    Caution(stringResource(R.string.codes_not_read, names))
}

@get:StringRes
internal val DtcKind.title: Int
    get() =
        when (this) {
            DtcKind.STORED -> R.string.stored_codes
            DtcKind.PENDING -> R.string.pending_codes
            DtcKind.PERMANENT -> R.string.permanent_codes
        }

@Composable
private fun CodeCard(
    code: DtcCode,
    description: String,
) {
    val resources = LocalResources.current
    val words = remember(resources) { AdviceTexts(resources) }
    val advice = DtcAdvice.of(code)
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            // One node for TalkBack; the button below stays its own.
            Column(
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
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
                UrgencyBadge(
                    advice?.urgency,
                    advice?.let { words.urgencies[it.urgency.name] }
                        ?: stringResource(R.string.advice_urgency_unknown),
                )
            }
            if (advice != null) AdviceDetails(code, advice, words)
        }
    }
}

/** Icon and words carry the meaning; the color only repeats it. */
@Composable
internal fun UrgencyBadge(
    urgency: DtcUrgency?,
    text: String,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) =
        when (urgency) {
            DtcUrgency.STOP -> colors.errorContainer to colors.onErrorContainer
            DtcUrgency.SOON -> colors.tertiaryContainer to colors.onTertiaryContainer
            DtcUrgency.LATER -> colors.secondaryContainer to colors.onSecondaryContainer
            null -> colors.surfaceContainerHighest to colors.onSurface
        }
    val icon =
        when (urgency) {
            DtcUrgency.STOP -> R.drawable.ic_warning
            DtcUrgency.SOON -> R.drawable.ic_schedule
            else -> R.drawable.ic_info
        }
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.small) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun AdviceDetails(
    code: DtcCode,
    advice: DtcAdvice,
    words: AdviceTexts,
) {
    val locale = LocalConfiguration.current.locales[0]
    var expanded by rememberSaveable(code.value) { mutableStateOf(false) }
    // A danger is never hidden behind a tap.
    advice.caution?.let { words.cautions[it.name] }?.let { Caution(it) }
    if (expanded) {
        AdviceList(R.string.advice_causes, advice.causes.mapNotNull { words.causes[it.name] }) { "•" }
        AdviceList(
            R.string.advice_checks,
            advice.checks.mapNotNull {
                words.checks[it.name]
            },
        ) { "${formatNumber(it + 1.0, 0, 0, locale)}." }
        Hint(stringResource(R.string.advice_disclaimer))
    }
    TextButton(onClick = { expanded = !expanded }) {
        Icon(
            painterResource(if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down),
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Text(
            stringResource(if (expanded) R.string.advice_hide else R.string.advice_show),
            modifier = Modifier.padding(start = Spacing.sm),
        )
    }
}

@Composable
private fun Caution(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AdviceList(
    title: Int,
    items: List<String>,
    mark: @Composable (Int) -> String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        items.forEachIndexed { i, text ->
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(mark(i), style = MaterialTheme.typography.bodyMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun CodeSectionPreview() {
    OcdTheme {
        CodeSection("Codes", listOf("P0301", "P0217", "P1171").map(::DtcCode), rememberDtcTexts())
    }
}
