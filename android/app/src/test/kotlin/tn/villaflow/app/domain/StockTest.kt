package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StockTest {
    private fun qty(text: String) = BigDecimal(text).setScale(3)

    private fun item(
        id: String,
        name: String,
        minimum: String = "0",
        target: String? = null,
        category: String = "hyg",
        location: String? = null,
        archived: Boolean = false
    ) = StockItem(
        id = id,
        content =
        StockItemContent(
            name,
            category,
            StockUnit.ROLL,
            qty(minimum),
            target?.let(::qty),
            location,
            null,
            null
        ),
        isArchived = archived,
        version = 1,
        createdAt = Instant.parse("2026-12-18T09:00:00Z")
    )

    private var clock = 0L

    private fun move(itemId: String, direction: Direction, quantity: String) = StockMovement(
        id = "m${clock++}",
        itemId = itemId,
        kind = if (direction == Direction.IN) StockMovementKind.IN else StockMovementKind.OUT,
        reason = if (direction == Direction.IN) StockReason.PURCHASE else StockReason.CONSUMPTION,
        direction = direction,
        quantity = qty(quantity),
        before = BigDecimal.ZERO,
        after = BigDecimal.ZERO,
        date = LocalDate.of(2026, 12, 18),
        comment = null,
        author = "Karim",
        createdAt = Instant.parse("2026-12-18T09:00:00Z").plusSeconds(clock)
    )

    @Test
    fun `whole units refuse decimals, litres and kilograms take three`() {
        assertEquals(qty("12"), parseQuantity("12", StockUnit.ROLL, zeroAllowed = true))
        assertEquals(qty("12"), parseQuantity("12,000", StockUnit.ROLL, zeroAllowed = true))
        assertNull(parseQuantity("1,5", StockUnit.ROLL, zeroAllowed = true))
        assertEquals(qty("2.5"), parseQuantity("2,5", StockUnit.LITER, zeroAllowed = true))
        assertEquals(qty("0.125"), parseQuantity("0.125", StockUnit.KG, zeroAllowed = true))
        assertNull(parseQuantity("0.1255", StockUnit.KG, zeroAllowed = true))
    }

    @Test
    fun `a quantity is never negative, and zero only where allowed`() {
        assertNull(parseQuantity("-1", StockUnit.UNIT, zeroAllowed = true))
        assertNull(parseQuantity("0", StockUnit.UNIT, zeroAllowed = false))
        assertEquals(qty("0"), parseQuantity("0", StockUnit.UNIT, zeroAllowed = true))
        assertNull(parseQuantity("douze", StockUnit.UNIT, zeroAllowed = true))
        assertNull(parseQuantity("", StockUnit.UNIT, zeroAllowed = true))
    }

    @Test
    fun `the level follows the threshold, and zero means out`() {
        assertEquals(StockLevel.OUT, stockLevel(qty("0"), qty("4")))
        assertEquals(StockLevel.LOW, stockLevel(qty("4"), qty("4")))
        assertEquals(StockLevel.AVAILABLE, stockLevel(qty("5"), qty("4")))
        // With a threshold of zero, nothing is low before it runs out.
        assertEquals(StockLevel.AVAILABLE, stockLevel(qty("1"), qty("0")))
        assertEquals(StockLevel.OUT, stockLevel(qty("0"), qty("0")))
    }

    @Test
    fun `the quantity is the sum of the movements and archived products leave the list`() {
        val stock = StockData(
            items = listOf(
                item("a", "Papier toilette", minimum = "4", target = "12"),
                item("b", "Chlore", archived = true)
            ),
            movements =
            listOf(move("a", Direction.IN, "10"), move("a", Direction.OUT, "7"), move("b", Direction.IN, "3"))
        )
        val tracked = stock.tracked()
        assertEquals(listOf("a"), tracked.map { it.item.id })
        assertEquals(qty("3"), tracked.single().quantity)
        assertEquals(StockLevel.LOW, tracked.single().level)
        assertEquals(qty("9"), tracked.single().suggested)
        assertEquals(qty("3"), stock.quantity("b"))
        assertEquals(listOf("m1", "m0"), stock.movementsOf("a").map { it.id })
    }

    @Test
    fun `nothing is suggested without a target, never less than zero`() {
        val withoutTarget = TrackedItem(item("a", "Savon"), qty("2"), StockLevel.AVAILABLE)
        assertNull(withoutTarget.suggested)
        val over = TrackedItem(item("a", "Savon", target = "5"), qty("8"), StockLevel.AVAILABLE)
        assertEquals(qty("0"), over.suggested)
    }

    @Test
    fun `the counts and the filters agree`() {
        val categories =
            listOf(StockCategory("hyg", "Hygiène", 1, true), StockCategory("pis", "Piscine", 2, true))
        val items = listOf(
            TrackedItem(item("a", "Papier toilette", location = "Réserve"), qty("0"), StockLevel.OUT),
            TrackedItem(item("b", "Chlore choc", category = "pis"), qty("2"), StockLevel.LOW),
            TrackedItem(item("c", "Savon"), qty("8"), StockLevel.AVAILABLE)
        )
        assertEquals(StockSummary(tracked = 3, available = 1, low = 1, out = 1), items.summary())
        assertEquals(
            listOf("b"),
            items.matching(StockFilter(level = StockLevel.LOW), categories).map {
                it.item.id
            }
        )
        assertEquals(
            listOf("b"),
            items.matching(StockFilter(categoryId = "pis"), categories).map {
                it.item.id
            }
        )
        // Search ignores accents and case, and looks at the place and the category too.
        assertEquals(
            listOf("a"),
            items.matching(StockFilter(query = "reserve"), categories).map {
                it.item.id
            }
        )
        assertEquals(
            listOf("b"),
            items.matching(StockFilter(query = "PISCINE"), categories).map {
                it.item.id
            }
        )
        assertTrue(items.matching(StockFilter(query = "zzz"), categories).isEmpty())
    }

    @Test
    fun `the home card and the stock list show the same products to buy again`() {
        val categories = listOf(StockCategory("hyg", "Hygiène", 1, true))
        val items = listOf(
            TrackedItem(item("a", "Chlore"), qty("1"), StockLevel.LOW),
            TrackedItem(item("b", "Savon"), qty("8"), StockLevel.AVAILABLE),
            TrackedItem(item("c", "Papier toilette"), qty("0"), StockLevel.OUT),
            TrackedItem(item("d", "Éponges"), qty("2"), StockLevel.LOW)
        )
        // Run out first, then low, each in the order of the list.
        assertEquals(listOf("c", "a", "d"), items.toRestock().map { it.item.id })
        val filter = StockFilter(restock = true)
        assertTrue(filter.isActive)
        assertEquals(
            items.toRestock().map { it.item.id }.toSet(),
            items.matching(filter, categories).map { it.item.id }.toSet()
        )
        assertTrue(listOf(items[1]).toRestock().isEmpty())
    }

    @Test
    fun `the form names what keeps it from being sent`() {
        val empty = StockItemForm(operationId = "op", categoryId = null, quantity = "1,5", target = "0")
        assertEquals(
            mapOf(
                StockField.NAME to AppError.NAME_REQUIRED,
                StockField.CATEGORY to AppError.CATEGORY_REQUIRED,
                StockField.QUANTITY to AppError.QUANTITY_INVALID,
                StockField.TARGET to AppError.QUANTITY_INVALID
            ),
            empty.errors(isNew = true)
        )
        // On an edit the quantity is not typed: movements move it.
        assertEquals(
            setOf(StockField.NAME, StockField.CATEGORY, StockField.TARGET),
            empty.errors(isNew = false).keys
        )
    }

    @Test
    fun `a valid form gives trimmed content with empty fields left out`() {
        val form = StockItemForm(
            operationId = "op",
            name = "  Chlore choc ",
            categoryId = "pis",
            unit = StockUnit.KG,
            quantity = "2,5",
            minimum = "",
            target = "5",
            location = " ",
            brand = "Bayrol"
        )
        val content = form.content()!!
        assertEquals("Chlore choc", content.name)
        assertEquals(qty("0"), content.minimum)
        assertEquals(qty("5"), content.target)
        assertNull(content.location)
        assertEquals("Bayrol", content.brand)
        assertEquals(qty("2.5"), form.startingQuantity())
    }

    @Test
    fun `editing starts from the product as saved`() {
        val saved = item("a", "Papier toilette", minimum = "4", target = "12", location = "Réserve")
        val form = StockItemForm.of(saved, "op")
        assertEquals("4", form.minimum)
        assertEquals("12", form.target)
        assertEquals(saved.content, form.content())
    }
}
