package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A preparation task tied to a product: its level, and where "Ajouter aux achats" leads. */
class PrepStockTest {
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
    private val soap = item("soap", "Savon", minimum = "1")
    private val gel = item("gel", "Gel douche", minimum = "2")
    private val old = item("old", "Bougies", archived = true)

    private val stock = StockData(
        items = listOf(paper, soap, gel, old),
        movements = listOf(stockIn("paper", "3"), stockIn("soap", "5"))
    )

    @Test
    fun `a task's product shows its quantity and its level`() {
        val low = stock.levelOf("paper")!!
        assertEquals(qty("3"), low.quantity)
        assertEquals(StockLevel.LOW, low.level)
        assertEquals(StockLevel.AVAILABLE, stock.levelOf("soap")!!.level)
        assertEquals(StockLevel.OUT, stock.levelOf("gel")!!.level)
        assertEquals(qty("0"), stock.levelOf("gel")!!.quantity.setScale(3))
    }

    @Test
    fun `no chip without a product, nor for an archived or unknown one`() {
        assertNull(stock.levelOf(null))
        assertNull(stock.levelOf("old"))
        assertNull(stock.levelOf("gone"))
    }

    @Test
    fun `a product not listed yet gets a new line, asking for what brings it to its target`() {
        val target = stock.shoppingTarget("paper", "op-1") as ShoppingTarget.New
        assertEquals("paper", target.form.itemId)
        assertEquals("op-1", target.form.operationId)
        assertEquals("9", target.form.wanted)
    }

    @Test
    fun `without a target the new line asks for no quantity`() {
        val target = stock.shoppingTarget("gel", "op-2") as ShoppingTarget.New
        assertEquals("", target.form.wanted)
    }

    @Test
    fun `a line to buy or bought is opened again, never a second one`() {
        listOf(ShoppingState.TO_BUY, ShoppingState.BOUGHT).forEach { state ->
            val listed = stock.copy(shopping = listOf(line("l1", itemId = "paper", state = state)))
            val target = listed.shoppingTarget("paper", "op-3")
            assertEquals(ShoppingTarget.Existing(listed.shopping.single()), target, "for a line $state")
        }
    }

    @Test
    fun `a received or cancelled line does not count, the product is listed again`() {
        val closed = stock.copy(
            shopping = listOf(
                line("l1", itemId = "paper", state = ShoppingState.RECEIVED),
                line("l2", itemId = "paper", state = ShoppingState.CANCELLED),
                line("l3", label = "Papier toilette")
            )
        )
        assertEquals(ShoppingTarget.New::class, closed.shoppingTarget("paper", "op-4")!!::class)
    }

    @Test
    fun `nothing to list for an archived product`() {
        assertNull(stock.shoppingTarget("old", "op-5"))
    }

    private fun checklist(id: String, zone: String, zoneOrder: Int, sort: Int, active: Boolean = true) =
        PrepChecklistItem(id, zone, zoneOrder, sort, id, null, true, null, active, 1)

    @Test
    fun `the checklist shows its active tasks by room, in the order chosen`() {
        val zones = listOf(
            checklist("b", "Salon", 2, 2),
            checklist("a", "Salon", 2, 1),
            checklist("off", "Salon", 2, 0, active = false),
            checklist("c", "Entrée", 1, 1)
        ).activeZones()
        assertEquals(listOf("Entrée", "Salon"), zones.map { it.name })
        assertEquals(listOf("a", "b"), zones[1].items.map { it.id })
    }

    @Test
    fun `a task of the checklist needs a title and a room`() {
        assertEquals(AppError.TITLE_REQUIRED, ChecklistForm(zone = "Salon").error())
        assertEquals(AppError.ZONE_REQUIRED, ChecklistForm(title = "Ranger").error())
        assertNull(ChecklistForm("Salon", "Ranger").error())
    }
}
