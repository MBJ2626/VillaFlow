package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StockCatalogTest {
    private val names = listOf(
        "Hygiène et salle de bain",
        "Nettoyage",
        "Consommables",
        "Cuisine et accueil",
        "Piscine",
        "Entretien et petites réparations",
        "Linge et literie",
        "Autres"
    )
    private val categories = names.mapIndexed { index, name -> StockCategory("c$index", name, index, true) }

    private fun item(name: String, archived: Boolean = false) = StockItem(
        id = name,
        content = StockItemContent(name, "c0", StockUnit.ROLL, BigDecimal.ZERO, null, null, null, null),
        isArchived = archived,
        version = 1,
        createdAt = Instant.EPOCH
    )

    @Test
    fun `every product of the list lands in a category the villa has`() {
        val sections = StockData(categories = categories).catalog()
        assertEquals(stockCatalog.size, sections.sumOf { it.products.size })
        assertEquals(names.dropLast(1), sections.map { it.category.name })
    }

    @Test
    fun `a product already followed leaves the list, an archived one comes back`() {
        val stock =
            StockData(
                categories = categories,
                items = listOf(item("papier TOILETTE"), item("Savon", archived = true))
            )
        val hygiene = stock.catalog().first().products.map { it.name }
        assertFalse("Papier toilette" in hygiene)
        assertTrue("Savon" in hygiene)
    }

    @Test
    fun `search ignores accents and a renamed category hides its products`() {
        assertEquals(
            listOf("Éponges"),
            StockData(categories = categories).catalog("eponge").flatMap {
                it.products
            }.map { it.name }
        )
        val renamed = categories.map { if (it.name == "Piscine") it.copy(name = "Bassin") else it }
        assertFalse(
            StockData(categories = renamed).catalog().any { section ->
                section.products.any {
                    it.name ==
                        "Chlore"
                }
            }
        )
    }
}
