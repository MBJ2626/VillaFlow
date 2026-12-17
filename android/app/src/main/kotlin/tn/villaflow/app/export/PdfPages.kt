package tn.villaflow.app.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withTranslation
import java.io.OutputStream

// A4 in points.
private const val PAGE_WIDTH = 595
private const val PAGE_HEIGHT = 842
private const val MARGIN = 40f
private const val BOTTOM = PAGE_HEIGHT - 56f
private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN
private const val CELL_GAP = 8f
private const val ROW_PADDING = 4f

private val INK = Color.rgb(0x14, 0x21, 0x3D)
private val MUTED = Color.rgb(0x59, 0x62, 0x7A)
private val NAVY = Color.rgb(0x0E, 0x2A, 0x6B)
private val LINE = Color.rgb(0xDF, 0xE4, 0xEE)

/** [weight] is its share of the width. */
data class PdfColumn(val title: String, val weight: Float, val isAmount: Boolean = false)

/** [detail] goes under the second cell. */
data class PdfRow(
    val cells: List<String>,
    val detail: List<String> = emptyList(),
    val isStruck: Boolean = false,
    val isTotal: Boolean = false
)

/** Writes from top to bottom and starts a new page when the current one is full. */
class PdfPages(private val footer: (Int) -> String) {
    private val document = PdfDocument()
    private var count = 0
    private lateinit var page: PdfDocument.Page
    private val canvas: Canvas get() = page.canvas
    private var y = MARGIN

    private val line = Paint().apply {
        color = LINE
        strokeWidth = 0.75f
    }

    init {
        startPage()
    }

    fun title(text: String) = paragraph(text, paint(18f, NAVY, bold = true), after = 4f)

    /** Never left alone at the bottom of a page. */
    fun heading(text: String) {
        y += 16f
        ensure(64f)
        paragraph(text, paint(12f, NAVY, bold = true), after = 6f)
    }

    fun figure(text: String) = paragraph(text, paint(22f, INK, bold = true), after = 2f)

    fun muted(text: String) = paragraph(text, paint(9f, MUTED), after = 2f)

    fun facts(vararg facts: Pair<String, String>) {
        facts.forEach { (name, value) ->
            val label = layout(name, paint(10f, MUTED), CONTENT_WIDTH * 2 / 3)
            val figure = layout(value, paint(10f, INK, bold = true), CONTENT_WIDTH / 3, isEnd = true)
            ensure(maxOf(label.height, figure.height) + 4f)
            label.drawAt(MARGIN)
            figure.drawAt(MARGIN + CONTENT_WIDTH * 2 / 3)
            y += maxOf(label.height, figure.height) + 4f
        }
        y += 6f
    }

    fun table(columns: List<PdfColumn>, rows: List<PdfRow>) {
        val titles = PdfRow(columns.map { it.title })
        val header = cells(columns, titles, isHeader = true)
        drawRow(columns, header)
        rows.forEach { row ->
            val cells = cells(columns, row)
            if (y + heightOf(cells) > BOTTOM) {
                startPage()
                drawRow(columns, header)
            }
            drawRow(columns, cells)
        }
    }

    /** Gives the number of pages. */
    fun close(): Int {
        finishPage()
        document.close()
        return count
    }

    fun save(output: OutputStream) {
        finishPage()
        document.writeTo(output)
        document.close()
    }

    private fun cells(columns: List<PdfColumn>, row: PdfRow, isHeader: Boolean = false) =
        columns.mapIndexed { index, column ->
            val style =
                when {
                    isHeader -> paint(8f, MUTED, bold = true)
                    row.isStruck -> paint(9f, MUTED).apply { isStrikeThruText = true }
                    else -> paint(9f, INK, bold = row.isTotal)
                }
            val width = widthOf(columns, column) - CELL_GAP
            val main = layout(row.cells[index], style, width, column.isAmount)
            val details = if (index == 1) row.detail else emptyList()
            listOf(main) + details.map { layout(it, paint(8f, MUTED), width) }
        }

    private fun widthOf(columns: List<PdfColumn>, column: PdfColumn) =
        CONTENT_WIDTH * column.weight / columns.map { it.weight }.sum()

    private fun heightOf(cells: List<List<StaticLayout>>) =
        cells.maxOf { parts -> parts.sumOf { it.height } } + 2 * ROW_PADDING

    private fun drawRow(columns: List<PdfColumn>, cells: List<List<StaticLayout>>) {
        val top = y
        var x = MARGIN
        cells.forEachIndexed { index, parts ->
            y = top + ROW_PADDING
            val width = widthOf(columns, columns[index])
            parts.forEach {
                // Amounts end on the edge of their column.
                it.drawAt(if (columns[index].isAmount) x + CELL_GAP else x)
                y += it.height
            }
            x += width
        }
        y = top + heightOf(cells)
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, line)
    }

    private fun paragraph(text: String, paint: TextPaint, after: Float) {
        val layout = layout(text, paint, CONTENT_WIDTH)
        ensure(layout.height.toFloat())
        layout.drawAt(MARGIN)
        y += layout.height + after
    }

    private fun ensure(height: Float) {
        if (y + height > BOTTOM) startPage()
    }

    private fun startPage() {
        if (count > 0) finishPage()
        count++
        page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, count).create())
        y = MARGIN
    }

    private fun finishPage() {
        y = PAGE_HEIGHT - 40f
        layout(footer(count), paint(8f, MUTED), CONTENT_WIDTH, isEnd = true).drawAt(MARGIN)
        document.finishPage(page)
    }

    private fun StaticLayout.drawAt(x: Float) {
        canvas.withTranslation(x, y) { draw(this) }
    }

    private fun layout(text: String, paint: TextPaint, width: Float, isEnd: Boolean = false) =
        StaticLayout.Builder
            .obtain(text, 0, text.length, paint, width.toInt())
            .setAlignment(if (isEnd) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .build()

    private fun paint(size: Float, ink: Int, bold: Boolean = false) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            textSize = size
            color = ink
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
}
