package tn.villaflow.app.domain

/** A product the app proposes, so that adding it takes only a quantity and a threshold. */
data class CatalogProduct(val name: String, val categoryName: String, val unit: StockUnit)

private const val HYGIENE = "Hygiène et salle de bain"
private const val CLEANING = "Nettoyage"
private const val CONSUMABLES = "Consommables"
private const val KITCHEN = "Cuisine et accueil"
private const val POOL = "Piscine"
private const val UPKEEP = "Entretien et petites réparations"
private const val LINEN = "Linge et literie"

/**
 * Benja's list of 18/12/2026. Names stay in French: once added, they are the product's name in the base,
 * like the categories they belong to.
 */
val stockCatalog: List<CatalogProduct> = listOf(
    CatalogProduct("Papier toilette", HYGIENE, StockUnit.ROLL),
    CatalogProduct("Savon", HYGIENE, StockUnit.BOTTLE),
    CatalogProduct("Shampoing", HYGIENE, StockUnit.BOTTLE),
    CatalogProduct("Mouchoirs", HYGIENE, StockUnit.BOX),
    CatalogProduct("Eau de Javel", CLEANING, StockUnit.BOTTLE),
    CatalogProduct("Liquide vaisselle", CLEANING, StockUnit.BOTTLE),
    CatalogProduct("Détergent", CLEANING, StockUnit.BOTTLE),
    CatalogProduct("Éponges", CLEANING, StockUnit.UNIT),
    CatalogProduct("Sacs-poubelle", CONSUMABLES, StockUnit.PACK),
    CatalogProduct("Essuie-tout", CONSUMABLES, StockUnit.ROLL),
    CatalogProduct("Papier aluminium", CONSUMABLES, StockUnit.ROLL),
    CatalogProduct("Café", KITCHEN, StockUnit.PACK),
    CatalogProduct("Sucre", KITCHEN, StockUnit.KG),
    CatalogProduct("Sel", KITCHEN, StockUnit.PACK),
    CatalogProduct("Huile", KITCHEN, StockUnit.LITER),
    CatalogProduct("Filtres à café", KITCHEN, StockUnit.BOX),
    CatalogProduct("Chlore", POOL, StockUnit.KG),
    CatalogProduct("Produits de traitement", POOL, StockUnit.BOTTLE),
    CatalogProduct("Tests de pH", POOL, StockUnit.BOX),
    CatalogProduct("Ampoules", UPKEEP, StockUnit.UNIT),
    CatalogProduct("Piles", UPKEEP, StockUnit.UNIT),
    CatalogProduct("Petits accessoires", UPKEEP, StockUnit.UNIT),
    CatalogProduct("Draps", LINEN, StockUnit.UNIT),
    CatalogProduct("Serviettes", LINEN, StockUnit.UNIT),
    CatalogProduct("Taies d'oreiller", LINEN, StockUnit.UNIT)
)

data class CatalogSection(val category: StockCategory, val products: List<CatalogProduct>)

/**
 * What can still be added, by category in the villa's order. A product already followed under the same
 * name (accents and case aside) is left out; so is a category the villa no longer uses.
 */
fun StockData.catalog(query: String = ""): List<CatalogSection> {
    val followed = items.filterNot { it.isArchived }.map { it.name.trim().searchable() }.toSet()
    val words = query.trim().searchable()
    return categories.filter { it.isActive }.mapNotNull { category ->
        stockCatalog
            .filter { it.categoryName.searchable() == category.name.searchable() }
            .filter { it.name.searchable() !in followed }
            .filter { words.isEmpty() || it.name.searchable().contains(words) }
            .takeIf { it.isNotEmpty() }
            ?.let { CatalogSection(category, it) }
    }
}

fun catalogProduct(name: String): CatalogProduct? = stockCatalog.firstOrNull { it.name == name }
