package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CsvTest {
    private fun line(vararg cells: Cell) = csv(listOf("A"), listOf(cells.toList())).lines()[1].trimEnd('\r')

    @Test
    fun `starts with the mark of UTF-8 and ends each line as Windows does`() {
        assertEquals("\uFEFFDate;Intitulé\r\n", csv(listOf("Date", "Intitulé"), emptyList()))
    }

    @Test
    fun `amounts use a decimal comma and no thousands separator`() {
        assertEquals(
            "1250,500;-3,00;",
            line(
                Cell.Amount(BigDecimal("1250.500")),
                Cell.Amount(BigDecimal("-3.00")),
                Cell.Amount(null)
            )
        )
    }

    @Test
    fun `dates are written the French way`() {
        assertEquals("05/12/2026", line(Cell.Day(LocalDate.of(2026, 12, 5))))
    }

    @Test
    fun `separators and quotes inside a text do not split it`() {
        assertEquals("\"Pompe ; \"\"neuve\"\"\";", line(Cell.Words("Pompe ; \"neuve\""), Cell.Words(null)))
        assertEquals("\uFEFFA\r\n\"a\nb\"\r\n", csv(listOf("A"), listOf(listOf(Cell.Words("a\nb")))))
    }

    @Test
    fun `a text that looks like a formula is shown, not computed`() {
        assertEquals(
            "'=1+1;'+216 20;'-5;'@x",
            line(*listOf("=1+1", "+216 20", "-5", "@x").map(Cell::Words).toTypedArray())
        )
    }
}
