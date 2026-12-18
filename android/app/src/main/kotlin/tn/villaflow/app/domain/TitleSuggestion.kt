package tn.villaflow.app.domain

/** What the title field offers while the user types. */
sealed interface TitleSuggestion {
    /** A product of the stock: choosing it also brings it into the purchase. */
    data class Product(val item: StockItem) : TitleSuggestion

    /** A title typed for an earlier expense. */
    data class Past(val title: String) : TitleSuggestion
}

/**
 * Products first, then earlier titles. A name matches when it, or one of its words, starts with the
 * letters typed; accents and case are ignored. Names that start with them come before the others.
 */
fun titleSuggestions(
    query: String,
    products: List<StockItem>,
    titles: List<String>,
    limit: Int = 5
): List<TitleSuggestion> {
    val typed = query.trim().searchable()
    if (typed.isEmpty()) return emptyList()

    fun rank(name: String): Int? {
        val key = name.searchable()
        return when {
            key == typed -> null
            key.startsWith(typed) -> 0
            key.split(' ', '-', '\'').any { it.startsWith(typed) } -> 1
            else -> null
        }
    }

    val active = products.filter { !it.isArchived }
    val productNames = active.map { it.name.searchable() }.toSet()
    val fromStock =
        active.mapNotNull { item -> rank(item.name)?.let { it to TitleSuggestion.Product(item) } }
            .sortedWith(compareBy({ it.first }, { it.second.item.name.searchable() }))
            .map { it.second }
    val fromPast =
        titles.filter { it.searchable() !in productNames }
            .mapNotNull { title -> rank(title)?.let { it to TitleSuggestion.Past(title) } }
            .sortedBy { it.first }
            .map { it.second }
    return (fromStock + fromPast).take(limit)
}

private val minorWords = setOf("et", "de", "des", "du", "la", "le", "les")

private fun String.words() = searchable().split(Regex("[^a-z]+")).filter {
    it.length > 1 && it !in minorWords
}.toSet()

/**
 * The expense category a purchase of this product goes to: the one sharing the most words with its stock
 * category ("Nettoyage" → "Nettoyage et ménage"), otherwise the consumables one. Null when none fits.
 */
fun expenseCategoryFor(stockCategory: StockCategory, categories: List<Category>): Category? {
    val words = stockCategory.name.words()
    val active = categories.filter { it.isActive }.sortedBy { it.sortOrder }
    return active
        .map { it to (it.name.words() intersect words).size }
        .filter { it.second > 0 }
        .maxByOrNull { it.second }
        ?.first
        ?: active.firstOrNull { "consommables" in it.name.words() }
}
