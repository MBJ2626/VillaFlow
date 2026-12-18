package tn.villaflow.app.domain

import java.math.BigDecimal

private const val TOP_PRODUCTS = 3

/** A product and how much of it left the stock during the period. */
data class Consumption(val item: StockItem, val quantity: BigDecimal)

/**
 * The stock part of the reports (spec Stocks section 13): no forecast and no valuation. The money is
 * that of the purchase expenses, counted once.
 */
data class StockReport(
    /** Today, whatever the period. */
    val tracked: Int,
    val low: Int,
    val out: Int,
    /** Movements of the period; a movement undone and its undoing count for neither. */
    val entries: Int,
    val exits: Int,
    /** Expenses that brought products in during the period, and what they cost. */
    val purchases: Int,
    val purchased: Money,
    /** The most consumed, most first. */
    val consumed: List<Consumption>
) {
    val isEmpty: Boolean get() = tracked == 0
}

fun VillaData.stockReport(period: Period): StockReport {
    val products = stock.tracked()
    val undone = stock.movements.mapNotNullTo(mutableSetOf()) { it.reversesId }
    val counted = stock.movements.filter {
        it.date in period && it.reversesId == null && it.id !in undone
    }
    val bought =
        counted.mapNotNull { it.expenseId }.distinct()
            .mapNotNull(::expense)
            .filter { it.voiding == null }
    val consumed =
        counted.filter { it.reason == StockReason.CONSUMPTION }
            .groupBy { it.itemId }
            .mapNotNull { (itemId, moves) ->
                stock.item(itemId)?.let { item -> Consumption(item, moves.sumOf { it.quantity }) }
            }
            .sortedWith(compareByDescending<Consumption> { it.quantity }.thenBy { it.item.name.searchable() })
            .take(TOP_PRODUCTS)
    return StockReport(
        tracked = products.size,
        low = products.count { it.level == StockLevel.LOW },
        out = products.count { it.level == StockLevel.OUT },
        entries = counted.count { it.direction == Direction.IN },
        exits = counted.count { it.direction == Direction.OUT },
        purchases = bought.size,
        purchased = bought.total(),
        consumed = consumed
    )
}
