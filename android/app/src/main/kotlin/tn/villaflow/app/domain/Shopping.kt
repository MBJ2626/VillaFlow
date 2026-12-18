package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import kotlinx.serialization.Serializable

/** Ticking a line ([BOUGHT]) changes nothing in stock: only the purchase recorded after does. */
enum class ShoppingState { TO_BUY, BOUGHT, RECEIVED, CANCELLED }

enum class ShoppingPriority { NORMAL, HIGH }

/** A line of the shared shopping list: a product of the stock, or a free line ([label]). */
data class ShoppingItem(
    val id: String,
    val itemId: String?,
    val label: String?,
    val wanted: BigDecimal?,
    val unit: StockUnit,
    val priority: ShoppingPriority,
    val note: String?,
    val state: ShoppingState,
    val version: Int,
    val author: String,
    val createdAt: Instant,
    /** Null once the server has it. */
    val local: LocalState? = null,
    val operationId: String? = null
) {
    val isOpen: Boolean get() = state == ShoppingState.TO_BUY || state == ShoppingState.BOUGHT
}

/** The name to show: the product's own, which may have been renamed since. */
fun ShoppingItem.name(stock: StockData): String = label ?: itemId?.let { stock.item(it)?.name }.orEmpty()

/** A product short of what it should have, and how much would bring it back (null without a target). */
data class RestockSuggestion(val item: TrackedItem, val quantity: BigDecimal?)

/** What is still to buy or bought, the urgent lines first, then by name. */
fun StockData.openShopping(): List<ShoppingItem> = shopping.filter { it.isOpen }
    .sortedWith(
        compareBy<ShoppingItem>({ it.priority != ShoppingPriority.HIGH }, { it.name(this).searchable() })
    )

/**
 * Products run out, low, or under their target, and not on the list yet. The quantity is what brings them
 * back to their target (spec Stocks section 8); without a target the app does not guess one.
 */
fun StockData.restockSuggestions(): List<RestockSuggestion> {
    val listed = shopping.filter { it.isOpen }.mapNotNull { it.itemId }.toSet()
    return tracked()
        .filter { it.item.id !in listed }
        .filter { tracked ->
            tracked.level != StockLevel.AVAILABLE || (tracked.suggested?.signum() ?: 0) > 0
        }
        .map { RestockSuggestion(it, it.suggested?.takeIf { quantity -> quantity.signum() > 0 }) }
        .sortedWith(compareBy({ it.item.level.ordinal * -1 }, { it.item.item.name.searchable() }))
}

/**
 * A line as typed. Adding works offline, so it is stored in the outbox and its names must stay.
 * Either [itemId] (a product) or [label] (a free line).
 */
@Serializable
data class ShoppingForm(
    val operationId: String,
    val itemId: String? = null,
    /** The product's name, shown in the outbox; or the free line itself. */
    val label: String = "",
    val unit: StockUnit = StockUnit.UNIT,
    val wanted: String = "",
    val priority: ShoppingPriority = ShoppingPriority.NORMAL,
    val note: String = ""
) {
    fun errors(): Map<ShoppingField, AppError> = buildMap {
        if (itemId == null && label.isBlank()) put(ShoppingField.LABEL, AppError.NAME_REQUIRED)
        if (wanted.isNotBlank() && parseQuantity(wanted, unit, zeroAllowed = false) == null) {
            put(ShoppingField.WANTED, AppError.QUANTITY_INVALID)
        }
    }

    fun parsedWanted(): BigDecimal? = wanted.takeIf {
        it.isNotBlank()
    }?.let { parseQuantity(it, unit, false) }

    companion object {
        fun of(item: StockItem, operationId: String, wanted: BigDecimal? = null) = ShoppingForm(
            operationId = operationId,
            itemId = item.id,
            label = item.name,
            unit = item.content.unit,
            wanted = wanted?.plain().orEmpty()
        )
    }
}

enum class ShoppingField { LABEL, WANTED }

/** A free line of the list bought with a purchase: it only leaves the list. */
@Serializable
data class SettledLine(val shoppingItemId: String, val label: String)

/** The line as the phone shows it before the server answers; nothing once the server has it. */
fun StockData.plusShopping(
    form: ShoppingForm,
    author: String,
    createdAt: Instant,
    local: LocalState
): StockData {
    if (shopping.any { it.operationId == form.operationId }) return this
    return copy(
        shopping = shopping + ShoppingItem(
            id = form.operationId,
            itemId = form.itemId,
            label = form.label.trim().takeIf { form.itemId == null },
            wanted = form.parsedWanted(),
            unit = form.unit,
            priority = form.priority,
            note = form.note.trim().ifEmpty { null },
            state = ShoppingState.TO_BUY,
            version = 0,
            author = author,
            createdAt = createdAt,
            local = local,
            operationId = form.operationId
        )
    )
}

/** Lines a purchase waiting to be sent will settle: they leave the list at once. */
fun StockData.settling(ids: Collection<String>): StockData = if (ids.isEmpty()) {
    this
} else {
    copy(
        shopping = shopping.map {
            if (it.id in ids &&
                it.isOpen
            ) {
                it.copy(state = ShoppingState.RECEIVED)
            } else {
                it
            }
        }
    )
}

/** The bought lines of the list, ready to be recorded as one purchase. */
fun StockData.boughtLines(): Pair<List<PurchaseLine>, List<SettledLine>> {
    val bought = openShopping().filter { it.state == ShoppingState.BOUGHT }
    val products = bought.mapNotNull { line ->
        val item = line.itemId?.let(::item)?.takeIf { !it.isArchived } ?: return@mapNotNull null
        PurchaseLine(item.id, item.name, item.content.unit, line.wanted?.plain().orEmpty(), line.id)
    }
    val free = bought.filter { it.itemId == null }.map { SettledLine(it.id, it.label.orEmpty()) }
    return products to free
}

/** Products low or run out, archived ones aside: the number on the Stocks tab. */
fun StockData.alertCount(): Int = tracked().count { it.level != StockLevel.AVAILABLE }
