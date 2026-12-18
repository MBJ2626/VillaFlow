package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tn.villaflow.app.expense
import tn.villaflow.app.snapshot

class StockReportTest {
    private fun qty(text: String) = BigDecimal(text).setScale(3)

    private val at = Instant.parse("2026-12-18T09:00:00Z")

    private fun item(id: String, name: String, minimum: String, archived: Boolean = false) = StockItem(
        id,
        StockItemContent(name, "hyg", StockUnit.ROLL, qty(minimum), null, null, null, null),
        archived,
        1,
        at
    )

    private var count = 0

    private fun move(
        itemId: String,
        direction: Direction,
        quantity: String,
        day: Int = 10,
        reason: StockReason = if (direction ==
            Direction.IN
        ) {
            StockReason.PURCHASE
        } else {
            StockReason.CONSUMPTION
        },
        expenseId: String? = null,
        reverses: String? = null
    ) = StockMovement(
        id = "m${count++}",
        itemId = itemId,
        kind = if (direction == Direction.IN) StockMovementKind.IN else StockMovementKind.OUT,
        reason = reason,
        direction = direction,
        quantity = qty(quantity),
        before = BigDecimal.ZERO,
        after = BigDecimal.ZERO,
        date = LocalDate.of(2026, 12, day),
        comment = null,
        author = "Karim",
        createdAt = at.plusSeconds(count.toLong()),
        reversesId = reverses,
        expenseId = expenseId
    )

    private val december = Period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))

    @Test
    fun `the stock of a month, its purchases counted once and its undone movements left out`() {
        val bought = move("paper", Direction.IN, "12", expenseId = "e1")
        val soap = move("soap", Direction.IN, "2", expenseId = "e1")
        val mistake = move("soap", Direction.OUT, "1")
        val movements = listOf(
            bought,
            soap,
            move("paper", Direction.OUT, "8"),
            move("soap", Direction.OUT, "1"),
            mistake,
            move("soap", Direction.IN, "1", reason = StockReason.REVERSAL, reverses = mistake.id),
            move("chlore", Direction.IN, "5", day = 30, expenseId = "voided"),
            move("paper", Direction.OUT, "1", day = 2).copy(date = LocalDate.of(2026, 11, 28))
        )
        val data = snapshot(
            expenses = listOf(expense("e1", amount = "40"), expense("voided", amount = "99", voided = true))
        )
            .copy(
                stock = StockData(
                    items = listOf(
                        item("paper", "Papier toilette", "4"),
                        item("soap", "Savon", "1"),
                        item("chlore", "Chlore", "0"),
                        item("old", "Ancien", "1", archived = true)
                    ),
                    movements = movements
                )
            ).with(emptyList())
        val report = data.stockReport(december)
        assertEquals(3, report.tracked, "archived products are not followed")
        assertEquals(2, report.low, "paper: 3 left for 4; soap: 1 left for 1")
        assertEquals(0, report.out)
        assertEquals(3, report.entries)
        assertEquals(2, report.exits)
        assertEquals(1, report.purchases, "one expense for two products; a cancelled one does not count")
        assertEquals(qty("40"), report.purchased.dinars)
        assertEquals(
            listOf("paper" to qty("8"), "soap" to qty("1")),
            report.consumed.map {
                it.item.id to
                    it.quantity
            }
        )
    }

    @Test
    fun `the badge counts products low or run out, archived ones aside`() {
        val stock = StockData(
            items = listOf(
                item("paper", "Papier", "4"),
                item("soap", "Savon", "1"),
                item("old", "Ancien", "1", true)
            ),
            movements = listOf(move("paper", Direction.IN, "3"), move("soap", Direction.IN, "5"))
        )
        assertEquals(1, stock.alertCount())
        assertEquals(2, stock.copy(movements = stock.movements.take(1)).alertCount())
    }
}
