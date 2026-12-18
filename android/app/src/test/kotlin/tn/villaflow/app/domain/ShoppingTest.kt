package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShoppingTest {
    private fun qty(text: String) = BigDecimal(text).setScale(3)

    private val at = Instant.parse("2026-12-18T09:00:00Z")

    private fun item(
        id: String,
        name: String,
        minimum: String = "0",
        target: String? = null,
        archived: Boolean = false
    ) = StockItem(
        id = id,
        content = StockItemContent(
            name,
            "hyg",
            StockUnit.ROLL,
            qty(minimum),
            target?.let(::qty),
            null,
            null,
            null
        ),
        isArchived = archived,
        version = 1,
        createdAt = at
    )

    private fun stockIn(itemId: String, quantity: String) = StockMovement(
        id = "in-$itemId",
        itemId = itemId,
        kind = StockMovementKind.IN,
        reason = StockReason.PURCHASE,
        direction = Direction.IN,
        quantity = qty(quantity),
        before = BigDecimal.ZERO,
        after = qty(quantity),
        date = LocalDate.of(2026, 12, 18),
        comment = null,
        author = "Karim",
        createdAt = at
    )

    private fun line(
        id: String,
        itemId: String? = null,
        label: String? = null,
        state: ShoppingState = ShoppingState.TO_BUY,
        wanted: String? = null,
        priority: ShoppingPriority = ShoppingPriority.NORMAL
    ) = ShoppingItem(
        id = id,
        itemId = itemId,
        label = label,
        wanted = wanted?.let(::qty),
        unit = StockUnit.ROLL,
        priority = priority,
        note = null,
        state = state,
        version = 1,
        author = "Karim",
        createdAt = at
    )

    private val paper = item("paper", "Papier toilette", minimum = "4", target = "12")
    private val chlorine = item("chlore", "Chlore", minimum = "1")
    private val soap = item("soap", "Savon", minimum = "1", target = "6")
    private val bulbs = item("bulbs", "Ampoules", minimum = "0", target = "4")

    private val stock = StockData(
        items = listOf(paper, chlorine, soap, bulbs),
        movements = listOf(stockIn("paper", "3"), stockIn("soap", "8"), stockIn("bulbs", "2"))
    )

    @Test
    fun `products out, low or under their target are suggested, with what brings them to the target`() {
        val suggestions = stock.restockSuggestions()
        // Out first, then low, then only under target; the soap is fine.
        assertEquals(listOf("chlore", "paper", "bulbs"), suggestions.map { it.item.item.id })
        assertNull(suggestions[0].quantity, "no target, no guess")
        assertEquals(qty("9"), suggestions[1].quantity)
        assertEquals(qty("2"), suggestions[2].quantity)
    }

    @Test
    fun `a product already on the list is not suggested again, until the line is closed`() {
        val listed = stock.copy(shopping = listOf(line("l1", itemId = "paper")))
        assertTrue(listed.restockSuggestions().none { it.item.item.id == "paper" })
        val bought = stock.copy(
            shopping = listOf(line("l1", itemId = "paper", state = ShoppingState.RECEIVED))
        )
        assertTrue(bought.restockSuggestions().any { it.item.item.id == "paper" })
    }

    @Test
    fun `urgent lines come first, then by name, and closed lines are gone`() {
        val data = stock.copy(
            shopping = listOf(
                line("a", itemId = "soap"),
                line("b", label = "Ampoule E27", priority = ShoppingPriority.HIGH),
                line("c", itemId = "chlore"),
                line("d", itemId = "paper", state = ShoppingState.CANCELLED)
            )
        )
        assertEquals(listOf("b", "c", "a"), data.openShopping().map { it.id })
        assertEquals("Chlore", data.openShopping()[1].name(data))
    }

    @Test
    fun `the basket becomes purchase lines with the quantities asked, free lines only leave the list`() {
        val data = stock.copy(
            shopping = listOf(
                line("a", itemId = "paper", state = ShoppingState.BOUGHT, wanted = "9"),
                line("b", label = "Ampoule E27", state = ShoppingState.BOUGHT),
                line("c", itemId = "chlore"),
                line("d", itemId = "soap", state = ShoppingState.BOUGHT)
            )
        )
        val (products, free) = data.boughtLines()
        assertEquals(
            listOf(
                PurchaseLine("paper", "Papier toilette", StockUnit.ROLL, "9", "a"),
                PurchaseLine("soap", "Savon", StockUnit.ROLL, "", "d")
            ),
            products
        )
        assertEquals(listOf(SettledLine("b", "Ampoule E27")), free)
    }

    @Test
    fun `a line needs a product or a name, and a quantity in the unit's steps`() {
        assertEquals(mapOf(ShoppingField.LABEL to AppError.NAME_REQUIRED), ShoppingForm("op").errors())
        assertTrue(ShoppingForm("op", label = "Ampoules").errors().isEmpty())
        assertEquals(
            mapOf(ShoppingField.WANTED to AppError.QUANTITY_INVALID),
            ShoppingForm.of(paper, "op").copy(wanted = "1,5").errors()
        )
        assertEquals(qty("9"), ShoppingForm.of(paper, "op", qty("9")).parsedWanted())
    }

    @Test
    fun `a line typed offline shows at once, then gives way to the server's`() {
        val form = ShoppingForm.of(paper, "op1", qty("9"))
        val shown = stock.plusShopping(form, "Karim", at, LocalState.WAITING)
        assertEquals(1, shown.shopping.size)
        assertEquals("paper", shown.shopping[0].itemId)
        assertNull(shown.shopping[0].label, "a product line shows the product's own name")
        val server = stock.copy(shopping = listOf(line("srv", itemId = "paper").copy(operationId = "op1")))
        assertEquals(server, server.plusShopping(form, "Karim", at, LocalState.WAITING))
    }

    @Test
    fun `a purchase waiting to be sent takes its lines off the list at once`() {
        val data = stock.copy(
            shopping = listOf(
                line("a", itemId = "paper", state = ShoppingState.BOUGHT),
                line("b", label = "X")
            )
        )
        val after = data.settling(listOf("a"))
        assertEquals(listOf("b"), after.openShopping().map { it.id })
    }
}
