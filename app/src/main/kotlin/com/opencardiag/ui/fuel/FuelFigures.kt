package com.opencardiag.ui.fuel

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import com.opencardiag.R
import com.opencardiag.ui.Labels
import com.opencardiag.ui.formatNumber
import com.opencardiag.ui.theme.Spacing
import kotlin.math.abs

/**
 * Must stay on one line: broken after the decimal mark, 13.4 reads as 13. Give a large one the full width, because
 * Android measures Persian digits slightly too narrow at 200 % font size and then breaks the line in any case.
 */
@Composable
internal fun MainFigure(
    value: Double?,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        figure(value, digits = 1),
        modifier = modifier,
        style = style,
        color = if (value == null) colors.onSurfaceVariant else colors.primary,
        maxLines = 1,
        softWrap = false,
    )
}

/** @param digits decimals. @param action a button that belongs to the value. */
@Composable
internal fun FigureRow(
    @StringRes label: Int,
    value: Double?,
    digits: Int,
    @StringRes unit: Int,
    showSign: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(stringResource(label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            val text = if (showSign && value != null) signed(value, digits) else figure(value, digits)
            Text("$text ${stringResource(unit)}", style = MaterialTheme.typography.titleMedium)
        }
        action?.invoke()
    }
}

/** In the user's digits, or a dash while unknown. */
@Composable
internal fun figure(
    value: Double?,
    digits: Int,
): String {
    val locale = LocalConfiguration.current.locales[0]
    return value?.let { formatNumber(it, digits, digits, locale) } ?: stringResource(R.string.value_unknown)
}

@Composable
private fun signed(
    value: Double,
    digits: Int,
): String = Labels.isolate((if (value < 0) "−" else "+") + figure(abs(value), digits))
