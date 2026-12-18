package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StockMovementTest {
    private val today = LocalDate.of(2026, 12, 18)
    private fun qty(text: String) = BigDecimal(text).setScale(3)

    private fun form(
        kind: StockMovementKind,
        quantity: String,
        comment: String = "",
        date: LocalDate = today
    ) = StockMovementForm(
        operationId = "op",
        itemId = "paper",
        itemName = "Papier toilette",
        unit = StockUnit.ROLL,
        kind = kind,
        quantity = quantity,
        date = date.toString(),
        comment = comment
    )

    @Test
    fun `an exit cannot take more than the phone knows is there`() {
        assertEquals(
            mapOf(StockMovementField.QUANTITY to AppError.STOCK_INSUFFICIENT),
            form(StockMovementKind.OUT, "13").errors(qty("12"), today)
        )
        assertTrue(form(StockMovementKind.OUT, "12").errors(qty("12"), today).isEmpty())
    }

    @Test
    fun `an entry moves something, whole rolls only`() {
        assertEquals(
            AppError.QUANTITY_INVALID,
            form(StockMovementKind.IN, "0").errors(qty("1"), today)[StockMovementField.QUANTITY]
        )
        assertEquals(
            AppError.QUANTITY_INVALID,
            form(StockMovementKind.IN, "1,5").errors(qty("1"), today)[StockMovementField.QUANTITY]
        )
    }

    @Test
    fun `an adjustment says why and changes something`() {
        assertEquals(
            mapOf(
                StockMovementField.QUANTITY to AppError.QUANTITY_UNCHANGED,
                StockMovementField.COMMENT to AppError.REASON_REQUIRED
            ),
            form(StockMovementKind.ADJUSTMENT, "12").errors(qty("12"), today)
        )
        assertTrue(form(StockMovementKind.ADJUSTMENT, "0", "Inventaire").errors(qty("12"), today).isEmpty())
    }

    @Test
    fun `never dated ahead`() {
        assertEquals(
            AppError.DATE_IN_FUTURE,
            form(
                StockMovementKind.IN,
                "2",
                date = today.plusDays(1)
            ).errors(qty("0"), today)[StockMovementField.DATE]
        )
    }

    @Test
    fun `a count becomes the difference with what is known`() {
        assertEquals(
            Triple(Direction.OUT, qty("3"), qty("9")),
            form(StockMovementKind.ADJUSTMENT, "9", "x").preview(qty("12"))
        )
        assertEquals(
            Triple(Direction.IN, qty("6"), qty("18")),
            form(StockMovementKind.IN, "6").preview(qty("12"))
        )
        assertNull(form(StockMovementKind.ADJUSTMENT, "12", "x").preview(qty("12")))
    }

    private fun movement(id: String, reason: StockReason = StockReason.RESTOCK, reverses: String? = null) =
        StockMovement(
            id, "paper", StockMovementKind.IN, reason, Direction.IN,
            qty(
                "1"
            ),
            qty("0"), qty("1"), today, null,
            "Karim", Instant.EPOCH, reversesId = reverses
        )

    @Test
    fun `only a movement not yet undone, and not an undoing, can be undone`() {
        val item = StockItem(
            "paper",
            StockItemContent("Papier toilette", "c", StockUnit.ROLL, qty("0"), null, null, null, null),
            false,
            1,
            Instant.EPOCH
        )
        val a = movement("a")
        val b = movement("b")
        val undo = movement("u", StockReason.REVERSAL, reverses = "a")
        val stock = StockData(items = listOf(item), movements = listOf(a, b, undo))
        assertFalse(stock.canReverse(a))
        assertTrue(stock.canReverse(b))
        assertFalse(stock.canReverse(undo))
        assertFalse(stock.canReverse(b.copy(local = LocalState.WAITING)))
        assertFalse(stock.canReverse(b.copy(fromReception = true)))
    }
}
