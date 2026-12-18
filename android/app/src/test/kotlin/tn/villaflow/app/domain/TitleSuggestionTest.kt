package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TitleSuggestionTest {
    private fun item(id: String, name: String, archived: Boolean = false) = StockItem(
        id,
        StockItemContent(name, "hyg", StockUnit.ROLL, BigDecimal.ZERO, null, null, null, null),
        archived,
        1,
        Instant.parse("2026-12-18T09:00:00Z")
    )

    private val products =
        listOf(
            item("paper", "Papier toilette"),
            item("soap", "Savon"),
            item("dish", "Liquide vaisselle"),
            item("old", "Papier journal", archived = true)
        )
    private val titles = listOf("Courses Carrefour", "Paiement jardinier", "Papier toilette")

    private fun names(query: String) = titleSuggestions(query, products, titles).map {
        when (it) {
            is TitleSuggestion.Product -> "product:" + it.item.name
            is TitleSuggestion.Past -> "past:" + it.title
        }
    }

    @Test
    fun `nothing is offered before the first letter`() {
        assertEquals(emptyList<String>(), names(" "))
    }

    @Test
    fun `products come first, starting with the letters typed, accents and case ignored`() {
        assertEquals(listOf("product:Papier toilette", "past:Paiement jardinier"), names("pa"))
        assertEquals(listOf("product:Savon"), names("SAV"))
    }

    @Test
    fun `a word inside the name matches too, after the names that start with it`() {
        assertEquals(listOf("product:Liquide vaisselle"), names("vais"))
        assertEquals(listOf("past:Courses Carrefour"), names("carre"))
    }

    @Test
    fun `a past title that is a product shows once, as the product`() {
        assertEquals(listOf("product:Papier toilette"), names("papier"))
    }

    @Test
    fun `archived products and the exact text already typed are left out`() {
        assertEquals(listOf("product:Savon"), names("sa"))
        assertEquals(emptyList<String>(), names("Savon"))
    }
}
