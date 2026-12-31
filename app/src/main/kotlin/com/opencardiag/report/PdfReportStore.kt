package com.opencardiag.report

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristic
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.view.View
import androidx.core.content.FileProvider
import androidx.core.graphics.withTranslation
import com.opencardiag.R
import com.opencardiag.core.obd.obd.DtcCode
import com.opencardiag.data.LanguageSettings
import com.opencardiag.ui.Dates
import com.opencardiag.ui.DtcTexts
import com.opencardiag.ui.Labels
import com.opencardiag.ui.pidLabel
import com.opencardiag.ui.title
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Renders a [DiagnosticReport] as an A4 PDF with Android's own [PdfDocument]: no library, works offline. Text is
 * laid out with [StaticLayout], which shapes Persian and handles mixed-direction lines; pages break between blocks.
 */
class PdfReportStore(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
) : ReportStore {
    private enum class Style { TITLE, HEADING, BODY, MUTED, ROW }

    /** [value] is only used by [Style.ROW]: label at the start, value at the end of the line. */
    private class Block(
        val style: Style,
        val text: String,
        val value: String? = null,
        val alert: Boolean = false,
    )

    override suspend fun save(report: DiagnosticReport): String =
        withContext(ioDispatcher) {
            val localized = LanguageSettings.localize(context)
            val dir = File(context.cacheDir, REPORT_DIR)
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create $REPORT_DIR")
            val file = File(dir, REPORT_FILE)
            render(localized, blocks(localized, report), file)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file).toString()
        }

    private fun blocks(
        ctx: Context,
        report: DiagnosticReport,
    ): List<Block> {
        val locale = ctx.resources.configuration.locales[0]
        val texts = DtcTexts.from(ctx.resources)
        val blocks = mutableListOf<Block>()
        blocks += Block(Style.TITLE, ctx.getString(R.string.report_title))
        val created = Dates.formatDateTime(report.createdAtMillis, locale)
        blocks += Block(Style.MUTED, ctx.getString(R.string.report_created, created))

        blocks += Block(Style.HEADING, ctx.getString(R.string.report_vehicle))
        val vin = report.vin ?: ctx.getString(R.string.not_available)
        blocks += Block(Style.ROW, ctx.getString(R.string.vin_label), vin)
        report.protocolName?.let { blocks += Block(Style.BODY, ctx.getString(R.string.report_protocol, it)) }
        val adapter = report.adapterName ?: ctx.getString(R.string.demo_adapter_name)
        blocks += Block(Style.MUTED, ctx.getString(R.string.status_connected, adapter))

        blocks += Block(Style.HEADING, ctx.getString(R.string.report_codes))
        when (report.milOn) {
            true -> blocks += Block(Style.BODY, ctx.getString(R.string.mil_on), alert = true)
            false -> blocks += Block(Style.BODY, ctx.getString(R.string.mil_off))
            null -> Unit
        }
        if (report.stored.isEmpty()) blocks += Block(Style.BODY, ctx.getString(R.string.no_stored_codes))
        blocks += codeBlocks(ctx.getString(R.string.stored_codes), report.stored, texts)
        blocks += codeBlocks(ctx.getString(R.string.pending_codes), report.pending, texts)
        blocks += codeBlocks(ctx.getString(R.string.permanent_codes), report.permanent, texts)
        report.unread.forEach {
            val text = ctx.getString(R.string.codes_not_read, ctx.getString(it.title))
            blocks += Block(Style.BODY, text, alert = true)
        }

        blocks += readinessBlocks(ctx, report)

        report.freezeFrame?.let { frame ->
            blocks += Block(Style.HEADING, ctx.getString(R.string.freeze_frame_title))
            frame.cause?.let { blocks += Block(Style.MUTED, ctx.getString(R.string.freeze_frame_cause, it.value)) }
            frame.values.forEach { item ->
                val value =
                    item.value?.let {
                        "${Labels.formatValue(it, item.unit, locale)} ${ctx.getString(Labels.unit(item.unit))}"
                    }
                        ?: ctx.getString(R.string.value_unknown)
                blocks += Block(Style.ROW, ctx.resources.pidLabel(item.key), value)
            }
        }
        blocks += Block(Style.MUTED, ctx.getString(R.string.report_footer))
        return blocks
    }

    private fun readinessBlocks(
        ctx: Context,
        report: DiagnosticReport,
    ): List<Block> {
        val incomplete = report.readiness.count { !it.complete }
        val total = report.readiness.size
        val res = ctx.resources
        val summary =
            when {
                total == 0 -> {
                    Block(Style.BODY, ctx.getString(R.string.readiness_none))
                }

                incomplete == 0 -> {
                    Block(Style.BODY, res.getQuantityString(R.plurals.readiness_all_complete, total, total))
                }

                else -> {
                    val text = res.getQuantityString(R.plurals.readiness_incomplete, incomplete, incomplete, total)
                    Block(Style.BODY, text, alert = true)
                }
            }
        val rows =
            report.readiness.map {
                val status = if (it.complete) R.string.readiness_complete else R.string.readiness_not_complete
                Block(Style.ROW, ctx.getString(Labels.monitor(it.monitor)), ctx.getString(status), alert = !it.complete)
            }
        val diesel =
            if (report.diesel) {
                listOf(
                    Block(Style.MUTED, ctx.getString(R.string.readiness_diesel)),
                )
            } else {
                emptyList()
            }
        return listOf(Block(Style.HEADING, ctx.getString(R.string.readiness_title)), summary) + diesel + rows
    }

    private fun codeBlocks(
        title: String,
        codes: List<DtcCode>,
        texts: DtcTexts,
    ): List<Block> {
        if (codes.isEmpty()) return emptyList()
        return listOf(Block(Style.BODY, title)) +
            codes.map { code -> Block(Style.ROW, texts.describe(code), code.value, alert = true) }
    }

    private fun render(
        ctx: Context,
        blocks: List<Block>,
        file: File,
    ) {
        val rtl = ctx.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val direction = if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR
        val laidOut = blocks.map { layout(it, direction) }

        // First pass: which page each block lands on, so the footer can say "page x of y".
        val pageOf = IntArray(blocks.size)
        var page = 0
        var y = MARGIN
        laidOut.forEachIndexed { i, (_, height) ->
            if (y + height > PAGE_HEIGHT - MARGIN - FOOTER_SPACE && y > MARGIN) {
                page++
                y = MARGIN
            }
            pageOf[i] = page
            y += height + GAP
        }
        val pageCount = page + 1

        val document = PdfDocument()
        try {
            var index = 0
            for (p in 0 until pageCount) {
                val pdfPage = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, p + 1).create())
                val canvas = pdfPage.canvas
                canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), ACCENT_BAR, Paint().apply { color = ACCENT })
                var top = MARGIN
                while (index < blocks.size && pageOf[index] == p) {
                    val (draw, height) = laidOut[index]
                    draw(canvas, top)
                    top += height + GAP
                    index++
                }
                val footer = ctx.getString(R.string.report_page, p + 1, pageCount)
                val (drawFooter, _) = layout(Block(Style.MUTED, footer), direction)
                drawFooter(canvas, PAGE_HEIGHT - MARGIN)
                document.finishPage(pdfPage)
            }
            file.outputStream().use { document.writeTo(it) }
        } finally {
            document.close()
        }
    }

    /** Returns a drawing function (canvas, top) and the block height. */
    private fun layout(
        block: Block,
        direction: TextDirectionHeuristic,
    ): Pair<(Canvas, Float) -> Unit, Float> {
        val paint = paint(block.style, block.alert && block.style != Style.ROW)
        val width = PAGE_WIDTH - 2 * MARGIN.toInt()
        if (block.style != Style.ROW) {
            val text = staticLayout(block.text, paint, width, direction)
            val extra = if (block.style == Style.HEADING) HEADING_SPACE else 0f
            return Pair({ canvas, top -> drawAt(canvas, text, MARGIN, top + extra) }, text.height + extra)
        }
        val valueWidth = (width * VALUE_COLUMN).toInt()
        val labelWidth = width - valueWidth - COLUMN_GAP
        val label = staticLayout(block.text, paint, labelWidth, direction)
        val valuePaint = paint(Style.ROW, block.alert)
        val value = staticLayout(block.value.orEmpty(), valuePaint, valueWidth, direction, opposite = true)
        val rtl = direction == TextDirectionHeuristics.RTL
        val labelX = if (rtl) MARGIN + valueWidth + COLUMN_GAP else MARGIN
        val valueX = if (rtl) MARGIN else MARGIN + labelWidth + COLUMN_GAP
        return Pair(
            { canvas, top ->
                drawAt(canvas, label, labelX, top)
                drawAt(canvas, value, valueX, top)
            },
            maxOf(label.height, value.height).toFloat(),
        )
    }

    private fun staticLayout(
        text: String,
        paint: TextPaint,
        width: Int,
        direction: TextDirectionHeuristic,
        opposite: Boolean = false,
    ): StaticLayout =
        StaticLayout.Builder
            .obtain(text, 0, text.length, paint, width)
            .setTextDirection(direction)
            .setAlignment(if (opposite) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, LINE_SPACING)
            .build()

    private fun drawAt(
        canvas: Canvas,
        layout: StaticLayout,
        x: Float,
        y: Float,
    ) {
        canvas.withTranslation(x, y) { layout.draw(this) }
    }

    private fun paint(
        style: Style,
        alert: Boolean,
    ) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        when (style) {
            Style.TITLE -> {
                textSize = TITLE_SIZE
                isFakeBoldText = true
                color = ACCENT
            }

            Style.HEADING -> {
                textSize = HEADING_SIZE
                isFakeBoldText = true
                color = ACCENT
            }

            Style.MUTED -> {
                textSize = SMALL_SIZE
                color = MUTED
            }

            Style.BODY, Style.ROW -> {
                textSize = BODY_SIZE
                color = INK
            }
        }
        if (alert) color = ALERT
    }

    companion object {
        const val REPORT_DIR = "reports"
        const val REPORT_FILE = "diagnostic-report.pdf"

        // A4 in PostScript points.
        private const val PAGE_WIDTH = 595
        private const val PAGE_HEIGHT = 842
        private const val MARGIN = 48f
        private const val FOOTER_SPACE = 28f
        private const val GAP = 6f
        private const val HEADING_SPACE = 12f
        private const val ACCENT_BAR = 10f
        private const val VALUE_COLUMN = 0.38f
        private const val COLUMN_GAP = 12
        private const val LINE_SPACING = 1.25f
        private const val TITLE_SIZE = 22f
        private const val HEADING_SIZE = 15f
        private const val BODY_SIZE = 11f
        private const val SMALL_SIZE = 9f

        // Print colors: the app's turquoise for structure, red only together with words like "not complete".
        private const val ACCENT = 0xFF006A60.toInt()
        private const val INK = 0xFF161D1C.toInt()
        private const val MUTED = 0xFF3F4947.toInt()
        private const val ALERT = 0xFFBA1A1A.toInt()
    }
}
