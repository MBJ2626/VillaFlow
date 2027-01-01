package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StockCountTest {
    private fun qty(text: String) = BigDecimal(text).setScale(3)

    private fun tracked(id: String, unit: StockUnit, quantity: String) = TrackedItem(
        StockItem(
            id = id,
            content = StockItemContent(id, "hyg", unit, qty("2"), null, null, null, null),
            isArchived = false,
            version = 1,
            createdAt = Instant.parse("2026-12-18T09:00:00Z")
        ),
        qty(quantity),
        StockLevel.AVAILABLE
    )

    @Test
    fun `the key of a line is the server's md5`() {
        // select md5('1111…' || '2222…')::uuid on the local database
        assertEquals(
            "aed2bc70-79b9-30b0-f313-19610c76ce32",
            countLineKey("11111111-1111-4111-8111-111111111111", "22222222-2222-4222-8222-222222222222")
        )
    }

    @Test
    fun `the difference is counted minus expected, and nothing when they agree`() {
        val paper = tracked("paper", StockUnit.ROLL, "10")
        assertEquals(qty("-7"), CountEntry(paper, "3").difference)
        assertEquals(qty("2"), CountEntry(paper, " 12 ").difference)
        assertNull(CountEntry(paper, "10").difference)
        assertNull(CountEntry(paper, "").difference)
        assertFalse(CountEntry(paper, "").isInvalid)
    }

    @Test
    fun `decimals only where the unit allows them, never below zero`() {
        assertTrue(CountEntry(tracked("paper", StockUnit.ROLL, "10"), "2,5").isInvalid)
        assertTrue(CountEntry(tracked("paper", StockUnit.ROLL, "10"), "-1").isInvalid)
        val chlorine = tracked("chlorine", StockUnit.KG, "3")
        assertEquals(qty("-0.5"), CountEntry(chlorine, "2,5").difference)
        assertEquals(qty("-3"), CountEntry(chlorine, "0").difference)
    }

    @Test
    fun `only valid counts that differ are sent`() {
        val entries = listOf(
            CountEntry(tracked("paper", StockUnit.ROLL, "10"), "3"),
            CountEntry(tracked("soap", StockUnit.UNIT, "6"), "6"),
            CountEntry(tracked("sponge", StockUnit.UNIT, "5"), ""),
            CountEntry(tracked("towel", StockUnit.UNIT, "5"), "1,5")
        )
        val form = entries.toForm("op", "2027-01-01")
        assertEquals(listOf("paper" to "3"), form.lines.map { it.itemId to it.counted })
        assertEquals(COUNT_COMMENT, form.comment)
    }

    @Test
    fun `before the server answers, each line shows as a count adjustment with the server's key`() {
        val form =
            StockCountForm("op", "2027-01-01", listOf(StockCountLine("paper", "Papier", StockUnit.ROLL, "3")))
        val movement = form.movements().single()
        assertEquals(countLineKey("op", "paper"), movement.operationId)
        assertEquals(StockMovementKind.ADJUSTMENT, movement.kind)
        assertEquals(StockReason.COUNT, movement.reason)
        assertEquals(Triple(Direction.OUT, qty("7"), qty("3")), movement.preview(qty("10")))
    }
}
