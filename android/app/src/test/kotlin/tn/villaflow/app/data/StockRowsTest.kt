package tn.villaflow.app.data

import java.math.BigDecimal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tn.villaflow.app.domain.Direction
import tn.villaflow.app.domain.StockReason
import tn.villaflow.app.domain.StockUnit

class StockRowsTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun item() = json.decodeFromString<StockItemRow>(
        """{"id":"i1","category_id":"c1","name":"Chlore","unit":"kg","minimum_quantity":2.5,""" +
            """"target_quantity":"10.000","location":"Local piscine","status":"active","version":3,""" +
            """"created_at":"2026-12-18T10:00:00+00:00"}"""
    ).toDomain()

    @Test
    fun `reads a product with exact quantities`() {
        val item = item()
        assertEquals(StockUnit.KG, item.content.unit)
        assertEquals(BigDecimal("2.500"), item.content.minimum)
        assertEquals(BigDecimal("10.000"), item.content.target)
        assertEquals(false, item.isArchived)
        assertEquals(3, item.version)
    }

    @Test
    fun `an edit sends only what changed, quantities as text`() {
        val saved = item().content
        val changes = saved.copy(minimum = BigDecimal("3.000"), location = null).changesFrom(saved)
        assertEquals(
            JsonObject(
                mapOf(
                    "minimum_quantity" to JsonPrimitive("3"),
                    "location" to JsonPrimitive(null as String?)
                )
            ),
            changes
        )
        assertTrue(saved.changesFrom(saved).isEmpty())
    }

    @Test
    fun `reads a movement and skips a reason this version does not know`() {
        fun row(reason: String) = json.decodeFromString<StockMovementRow>(
            """{"id":"m1","stock_item_id":"i1","kind":"in","reason":"$reason","direction":"in",""" +
                """"quantity":"12.000","quantity_before":0,"quantity_after":12,""" +
                """"movement_date":"2026-12-18",""" +
                """"created_at":"2026-12-18T10:00:00+00:00","author":{"full_name":"Karim"}}"""
        ).toDomain()
        val movement = row("initial")!!
        assertEquals(StockReason.INITIAL, movement.reason)
        assertEquals(Direction.IN, movement.direction)
        assertEquals(BigDecimal("12.000"), movement.quantity)
        assertEquals("Karim", movement.author)
        assertNull(row("gift"))
    }
}
