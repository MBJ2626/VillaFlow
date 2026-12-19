package tn.villaflow.app.domain

/**
 * What a task tied to a product shows: the product as it stands now, with its quantity and level. Null when
 * the task has no product, or when the product was archived since.
 */
fun StockData.levelOf(itemId: String?): TrackedItem? {
    val item = itemId?.let(::item)?.takeUnless { it.isArchived } ?: return null
    val quantity = quantity(item.id)
    return TrackedItem(item, quantity, stockLevel(quantity, item.content.minimum))
}

/** Where "Ajouter aux achats" leads from a task: the line already open for its product, or a new one. */
sealed interface ShoppingTarget {
    data class Existing(val line: ShoppingItem) : ShoppingTarget

    data class New(val form: ShoppingForm) : ShoppingTarget
}

/**
 * One open line per product, as the server wants: a line to buy or bought is opened again instead of a
 * second one. A new line asks for what brings the product back to its target, when it has one.
 */
fun StockData.shoppingTarget(itemId: String, operationId: String): ShoppingTarget? {
    val tracked = levelOf(itemId) ?: return null
    shopping.firstOrNull { it.itemId == itemId && it.isOpen }?.let { return ShoppingTarget.Existing(it) }
    return ShoppingTarget.New(
        ShoppingForm.of(
            tracked.item,
            operationId,
            tracked.suggested?.takeIf {
                it.signum() >
                    0
            }
        )
    )
}
