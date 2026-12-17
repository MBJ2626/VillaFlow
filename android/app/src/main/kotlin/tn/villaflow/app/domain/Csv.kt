package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** A cell, so that Excel receives numbers and dates it can compute with. */
sealed interface Cell {
    data class Words(val text: String?) : Cell

    /** Written with the decimals it has. */
    data class Amount(val value: BigDecimal?) : Cell

    data class Day(val date: LocalDate) : Cell
}

// Tells Excel that the accents are in UTF-8.
private const val BYTE_ORDER_MARK = "\uFEFF"
private const val SEPARATOR = ";"
private const val LINE_END = "\r\n"
private val day = DateTimeFormatter.ofPattern("dd/MM/yyyy")

// What makes Excel compute a cell instead of showing it.
private val formulaStarts = setOf('=', '+', '-', '@', '\t', '\r')

/** A file that opens with a double click in a French Excel. */
fun csv(header: List<String>, rows: List<List<Cell>>): String =
    (listOf(header.map(Cell::Words)) + rows).joinToString("", prefix = BYTE_ORDER_MARK) { row ->
        row.joinToString(SEPARATOR, postfix = LINE_END) { it.written() }
    }

private fun Cell.written(): String = when (this) {
    is Cell.Words -> text.orEmpty().written()
    is Cell.Amount -> value?.toPlainString()?.replace('.', ',').orEmpty()
    is Cell.Day -> date.format(day)
}

private fun String.written(): String {
    val safe = if (firstOrNull() in formulaStarts) "'$this" else this
    val needsQuotes = safe.any { it == '"' || it == ';' || it == '\n' || it == '\r' }
    return if (needsQuotes) "\"${safe.replace("\"", "\"\"")}\"" else safe
}
