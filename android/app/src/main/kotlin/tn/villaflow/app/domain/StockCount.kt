package tn.villaflow.app.domain

import java.math.BigDecimal
import java.security.MessageDigest
import kotlinx.serialization.Serializable

/** What the history shows on each adjustment of a quick inventory. */
const val COUNT_COMMENT = "Inventaire rapide"

/** A product as counted. [counted] stays text, as typed. Stored in the outbox, so the names must stay. */
@Serializable
data class StockCountLine(
    val itemId: String,
    val itemName: String,
    val unit: StockUnit,
    val counted: String
) {
    val parsed: BigDecimal? get() = parseQuantity(counted, unit, zeroAllowed = true)
}

/**
 * Several products counted in one go (roadmap P1.3). Only the products whose count differs are sent.
 * The server compares each count with what it holds when the count arrives: the count wins (choice 4A).
 */
@Serializable
data class StockCountForm(
    val operationId: String,
    val date: String,
    val lines: List<StockCountLine>,
    val comment: String = COUNT_COMMENT
) {
    /** The key of the adjustment the server makes for [itemId]: the same md5 as record_stock_count. */
    fun lineKey(itemId: String): String = countLineKey(operationId, itemId)

    /** One adjustment per line, as the stock shows it before the server answers. */
    fun movements(): List<StockMovementForm> = lines.map { line ->
        StockMovementForm(
            operationId = lineKey(line.itemId),
            itemId = line.itemId,
            itemName = line.itemName,
            unit = line.unit,
            kind = StockMovementKind.ADJUSTMENT,
            reason = StockReason.COUNT,
            quantity = line.counted,
            date = date,
            comment = comment
        )
    }
}

/** Postgres `md5(a || b)::uuid`. */
fun countLineKey(operationId: String, itemId: String): String {
    val hex = MessageDigest.getInstance("MD5").digest((operationId + itemId).toByteArray())
        .joinToString("") { "%02x".format(it) }
    return "${hex.take(
        8
    )}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.drop(20)}"
}

/** One product on the count screen: what the phone knows, and what the person typed. */
data class CountEntry(val tracked: TrackedItem, val typed: String = "") {
    val counted: BigDecimal? get() = typed.takeIf {
        it.isNotBlank()
    }?.let { parseQuantity(it, tracked.item.content.unit, zeroAllowed = true) }
    val isInvalid: Boolean get() = typed.isNotBlank() && counted == null

    /** Counted minus expected; null while nothing valid is typed, or when they agree. */
    val difference: BigDecimal? get() = counted?.subtract(tracked.quantity)?.takeIf { it.signum() != 0 }
}

/** The entries to send: typed, valid, and different from what the phone knows. */
fun List<CountEntry>.changes(): List<CountEntry> = filter { !it.isInvalid && it.difference != null }

fun List<CountEntry>.toForm(operationId: String, date: String): StockCountForm = StockCountForm(
    operationId = operationId,
    date = date,
    lines = changes().map {
        StockCountLine(
            it.tracked.item.id,
            it.tracked.item.name,
            it.tracked.item.content.unit,
            it.typed.trim()
        )
    }
)
