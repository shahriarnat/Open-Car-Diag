package com.opencardiag.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.opencardiag.R
import com.opencardiag.ui.theme.LiveValueStyle
import com.opencardiag.ui.theme.OcdTheme
import com.opencardiag.ui.theme.Spacing
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveChartSheet(
    chart: LiveChartUi,
    onDismiss: () -> Unit,
) {
    // Fully expanded and scrollable: in landscape a half-open sheet would hide the chart itself.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState =
            rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
    ) {
        LiveChartContent(
            chart,
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl),
        )
    }
}

@Composable
fun LiveChartContent(
    chart: LiveChartUi,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val unknown = stringResource(R.string.value_unknown)
    val values = chart.samples.mapNotNull { it.value }
    val format = { v: Double? -> v?.let { Labels.formatValue(it, chart.unit, locale) } ?: unknown }
    val current = format(chart.samples.lastOrNull { it.value != null }?.value)
    val low = format(values.minOrNull())
    val high = format(values.maxOrNull())
    val label = pidLabel(chart.key)
    val unit = stringResource(Labels.unit(chart.unit))
    val description = stringResource(R.string.chart_description, label, current, low, high, unit)
    val seconds = NumberFormat.getIntegerInstance(locale).format(chart.windowMs / MS_PER_SECOND)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text(label, style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(current, style = LiveValueStyle)
            Text(unit, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = Spacing.xs))
        }
        if (values.isEmpty()) {
            Text(stringResource(R.string.chart_waiting), style = MaterialTheme.typography.bodyMedium)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xl)) {
                Text(stringResource(R.string.chart_min, low), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.chart_max, high), style = MaterialTheme.typography.bodyMedium)
            }
        }
        LineChart(
            samples = chart.samples,
            windowMs = chart.windowMs,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .semantics { contentDescription = description },
        )
        Text(
            stringResource(R.string.chart_window, seconds),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Time runs left to right with the newest value at the right edge, also in the right-to-left layout: a Canvas is not
 * mirrored, and charts read this way in Persian apps too. Missing answers break the line instead of dropping to zero.
 */
@Composable
private fun LineChart(
    samples: List<Sample>,
    windowMs: Long,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        for (i in 0 until GRID_LINES) {
            val y = size.height * i / (GRID_LINES - 1)
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
        val values = samples.mapNotNull { it.value }
        if (values.isEmpty()) return@Canvas
        val end = samples.last().timeMs
        val start = end - windowMs
        val flat = values.max() == values.min()
        val low = if (flat) values.min() - 1 else values.min()
        val high = if (flat) values.max() + 1 else values.max()

        inset(horizontal = 0f, vertical = 8.dp.toPx()) {
            fun point(sample: Sample, value: Double) =
                Offset(
                    x = (sample.timeMs - start).toFloat() / windowMs * size.width,
                    y = size.height - ((value - low) / (high - low)).toFloat() * size.height,
                )

            val path = Path()
            var penDown = false
            for (sample in samples) {
                val value = sample.value
                if (value == null) {
                    penDown = false
                } else {
                    val p = point(sample, value)
                    if (penDown) path.lineTo(p.x, p.y) else path.moveTo(p.x, p.y)
                    penDown = true
                }
            }
            drawPath(path, lineColor, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val latest = samples.last { it.value != null }
            latest.value?.let { drawCircle(lineColor, radius = 5.dp.toPx(), center = point(latest, it)) }
        }
    }
}

private const val GRID_LINES = 4
private const val MS_PER_SECOND = 1_000L

@PreviewLightDark
@Composable
private fun LiveChartPreview() {
    val samples =
        (0 until 40).map { i ->
            Sample(timeMs = i * 1_500L, value = if (i in 20..22) null else 800.0 + (i % 7) * 25)
        }
    OcdTheme {
        LiveChartContent(LiveChartUi("engine_rpm", "rpm", 60_000L, samples), Modifier.padding(Spacing.lg))
    }
}
