package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.Serializable

/** Fixed for the life of a product: packs are never turned into units. */
enum class StockUnit(val allowsDecimals: Boolean = false) {
    UNIT,
    ROLL,
    PACK,
    BOTTLE,
    LITER(allowsDecimals = true),
    KG(allowsDecimals = true),
    BOX,
    BAG
}

/** Spec Stocks section 7. With a threshold of zero, nothing is low before it runs out. */
enum class StockLevel { AVAILABLE, LOW, OUT }

fun stockLevel(quantity: BigDecimal, minimum: BigDecimal): StockLevel = when {
    quantity.signum() == 0 -> StockLevel.OUT
    quantity <= minimum -> StockLevel.LOW
    else -> StockLevel.AVAILABLE
}

data class StockCategory(val id: String, val name: String, val sortOrder: Int, val isActive: Boolean)

/** What a person sets on a product. The quantity is not part of it: only movements change it. */
data class StockItemContent(
    val name: String,
    val categoryId: String,
    val unit: StockUnit,
    val minimum: BigDecimal,
    val target: BigDecimal?,
    val location: String?,
    val brand: String?,
    val notes: String?
)

data class StockItem(
    val id: String,
    val content: StockItemContent,
    val isArchived: Boolean,
    val version: Int,
    val createdAt: Instant
) {
    val name: String get() = content.name
}

enum class StockMovementKind { IN, OUT, ADJUSTMENT }

enum class StockReason {
    INITIAL,
    PURCHASE,
    RESTOCK,
    RETURN,
    CONSUMPTION,
    DAMAGED,
    OTHER,
    COUNT,
    ENTRY_ERROR,
    DIFFERENCE,
    REVERSAL
}

data class StockMovement(
    val id: String,
    val itemId: String,
    val kind: StockMovementKind,
    val reason: StockReason,
    val direction: Direction,
    val quantity: BigDecimal,
    val before: BigDecimal,
    val after: BigDecimal,
    val date: LocalDate,
    val comment: String?,
    val author: String,
    val createdAt: Instant,
    /** The movement this one undoes. */
    val reversesId: String? = null,
    /** Brought by a purchase: undone with it, not alone. */
    val fromReception: Boolean = false,
    /** The expense that paid for it, for an entry of a purchase. */
    val expenseId: String? = null,
    val receptionId: String? = null,
    /** Null once the server has it. */
    val local: LocalState? = null,
    /** Set by the phone that entered it: its queued copy is the same movement. */
    val operationId: String? = null
) {
    /** Signed: what it adds to the stock. */
    val change: BigDecimal get() = if (direction == Direction.IN) quantity else quantity.negate()
}

/** Stock as last read. Movements are oldest first. */
data class StockData(
    val categories: List<StockCategory> = emptyList(),
    val items: List<StockItem> = emptyList(),
    val movements: List<StockMovement> = emptyList(),
    /** The shopping list, every line ever added: received and cancelled ones are kept. */
    val shopping: List<ShoppingItem> = emptyList()
) {
    private val quantities: Map<String, BigDecimal> by lazy {
        movements.groupBy { it.itemId }.mapValues { (_, all) ->
            all.fold(BigDecimal.ZERO) { sum, m ->
                sum +
                    m.change
            }
        }
    }

    fun quantity(itemId: String): BigDecimal = quantities[itemId] ?: BigDecimal.ZERO

    fun item(id: String): StockItem? = items.firstOrNull { it.id == id }

    fun category(id: String): StockCategory? = categories.firstOrNull { it.id == id }

    /** Latest first. */
    fun movementsOf(itemId: String): List<StockMovement> =
        movements.filter { it.itemId == itemId }.sortedByDescending { it.createdAt }

    fun movement(id: String): StockMovement? = movements.firstOrNull { it.id == id }

    fun isReversed(id: String): Boolean = movements.any { it.reversesId == id }

    /** What can still be undone: not an undoing itself, not a purchase, not already undone, sent. */
    fun canReverse(movement: StockMovement): Boolean = movement.reason != StockReason.REVERSAL &&
        !movement.fromReception &&
        movement.local == null &&
        !isReversed(movement.id) &&
        item(movement.itemId)?.isArchived == false

    /** The products still followed, with their quantity and level, by name. */
    fun tracked(): List<TrackedItem> = items.filterNot { it.isArchived }
        .map { item ->
            val quantity = quantity(item.id)
            TrackedItem(item, quantity, stockLevel(quantity, item.content.minimum))
        }
        .sortedBy { it.item.name.searchable() }
}

data class TrackedItem(val item: StockItem, val quantity: BigDecimal, val level: StockLevel) {
    /** max(0, target − quantity); null without a target (spec Stocks section 8). */
    val suggested: BigDecimal?
        get() = item.content.target?.let { (it - quantity).max(BigDecimal.ZERO.setScale(QUANTITY_DECIMALS)) }
}

/** The four counts at the top of the screen, which also filter the list. */
data class StockSummary(val tracked: Int, val available: Int, val low: Int, val out: Int)

fun List<TrackedItem>.summary() = StockSummary(
    tracked = size,
    available = count { it.level == StockLevel.AVAILABLE },
    low = count { it.level == StockLevel.LOW },
    out = count { it.level == StockLevel.OUT }
)

/** [level] null shows every product. [restock] keeps those low or run out, as the home card lists them. */
data class StockFilter(
    val query: String = "",
    val level: StockLevel? = null,
    val categoryId: String? = null,
    val restock: Boolean = false
) {
    val isActive: Boolean get() = query.isNotBlank() || level != null || categoryId != null || restock
}

/** The products to buy again: low or run out, those run out first. */
fun List<TrackedItem>.toRestock(): List<TrackedItem> =
    filter { it.level != StockLevel.AVAILABLE }.sortedBy { it.level != StockLevel.OUT }

fun List<TrackedItem>.matching(filter: StockFilter, categories: List<StockCategory>): List<TrackedItem> {
    val words = filter.query.trim().searchable()
    val names = categories.associate { it.id to it.name }
    return filter { tracked ->
        val content = tracked.item.content
        (filter.level == null || tracked.level == filter.level) &&
            (!filter.restock || tracked.level != StockLevel.AVAILABLE) &&
            (filter.categoryId == null || content.categoryId == filter.categoryId) &&
            (
                words.isEmpty() ||
                    listOf(content.name, content.location, content.brand, names[content.categoryId])
                        .any { it.orEmpty().searchable().contains(words) }
                )
    }
}

/** A product as typed in its form. Quantities stay text until they are valid. */
@Serializable
data class StockItemForm(
    val operationId: String,
    val name: String = "",
    val categoryId: String? = null,
    val unit: StockUnit = StockUnit.UNIT,
    val quantity: String = "0",
    val minimum: String = "0",
    val target: String = "",
    val location: String = "",
    val brand: String = "",
    val notes: String = ""
) {
    /** By field, what keeps the form from being sent. [isNew] adds the starting quantity. */
    fun errors(isNew: Boolean): Map<StockField, AppError> = buildMap {
        if (name.isBlank()) put(StockField.NAME, AppError.NAME_REQUIRED)
        if (categoryId == null) put(StockField.CATEGORY, AppError.CATEGORY_REQUIRED)
        if (isNew && parseQuantity(quantity, unit, zeroAllowed = true) == null) {
            put(StockField.QUANTITY, AppError.QUANTITY_INVALID)
        }
        if (parseQuantity(minimum.ifBlank { "0" }, unit, zeroAllowed = true) == null) {
            put(StockField.MINIMUM, AppError.QUANTITY_INVALID)
        }
        if (target.isNotBlank() && parseQuantity(target, unit, zeroAllowed = false) == null) {
            put(StockField.TARGET, AppError.QUANTITY_INVALID)
        }
    }

    fun content(): StockItemContent? {
        if (errors(isNew = false).isNotEmpty()) return null
        return StockItemContent(
            name = name.trim(),
            categoryId = categoryId ?: return null,
            unit = unit,
            minimum = parseQuantity(minimum.ifBlank { "0" }, unit, zeroAllowed = true) ?: return null,
            target = target.takeIf { it.isNotBlank() }?.let { parseQuantity(it, unit, zeroAllowed = false) },
            location = location.trim().ifEmpty { null },
            brand = brand.trim().ifEmpty { null },
            notes = notes.trim().ifEmpty { null }
        )
    }

    /** Null when the form is not valid for a new product. */
    fun startingQuantity(): BigDecimal? = parseQuantity(quantity, unit, zeroAllowed = true)

    companion object {
        fun of(item: StockItem, operationId: String) = StockItemForm(
            operationId = operationId,
            name = item.content.name,
            categoryId = item.content.categoryId,
            unit = item.content.unit,
            quantity = "0",
            minimum = item.content.minimum.plain(),
            target = item.content.target?.plain().orEmpty(),
            location = item.content.location.orEmpty(),
            brand = item.content.brand.orEmpty(),
            notes = item.content.notes.orEmpty()
        )
    }
}

enum class StockField { NAME, CATEGORY, QUANTITY, MINIMUM, TARGET }

private const val QUANTITY_DECIMALS = 3
private val QUANTITY_LIMIT = BigDecimal("1000000000")

/**
 * The rules of the server (private.parse_quantity): never negative, at most three decimals, and whole
 * for anything but litres and kilograms. A comma is read as a decimal point.
 */
fun parseQuantity(text: String, unit: StockUnit, zeroAllowed: Boolean): BigDecimal? {
    val value = text.trim().replace(',', '.').toBigDecimalOrNull() ?: return null
    val stripped = value.stripTrailingZeros()
    return when {
        value.signum() < 0 -> null
        value.signum() == 0 && !zeroAllowed -> null
        value >= QUANTITY_LIMIT -> null
        stripped.scale() > QUANTITY_DECIMALS -> null
        !unit.allowsDecimals && stripped.scale() > 0 -> null
        else -> value.setScale(QUANTITY_DECIMALS)
    }
}

/** 12.500 as 12.5, 6.000 as 6: what a person would type. */
fun BigDecimal.plain(): String = stripTrailingZeros().toPlainString()

/** Reasons offered for each kind, in the order of the form. */
val StockMovementKind.reasons: List<StockReason>
    get() = when (this) {
        // A purchase comes in with its expense, never alone.
        StockMovementKind.IN -> listOf(StockReason.RESTOCK, StockReason.RETURN)
        StockMovementKind.OUT -> listOf(StockReason.CONSUMPTION, StockReason.DAMAGED, StockReason.OTHER)
        StockMovementKind.ADJUSTMENT -> listOf(
            StockReason.COUNT,
            StockReason.ENTRY_ERROR,
            StockReason.DIFFERENCE
        )
    }

/**
 * An entry, an exit or an adjustment as typed. For an adjustment, [quantity] is what was counted: the
 * server works out the difference, so a count made offline stays right whatever arrived meanwhile.
 * Stored in the outbox, so the names must stay.
 */
@Serializable
data class StockMovementForm(
    val operationId: String,
    val itemId: String,
    /** Shown in the outbox, which has no access to the product. */
    val itemName: String,
    val unit: StockUnit,
    val kind: StockMovementKind,
    val reason: StockReason = kind.reasons.first(),
    val quantity: String = "",
    val date: String,
    val comment: String = ""
) {
    /** [current] is the quantity the phone knows; the server checks again on arrival. */
    fun errors(current: BigDecimal, today: LocalDate): Map<StockMovementField, AppError> = buildMap {
        if (LocalDate.parse(date) > today) put(StockMovementField.DATE, AppError.DATE_IN_FUTURE)
        val value = parseQuantity(quantity, unit, zeroAllowed = kind == StockMovementKind.ADJUSTMENT)
        when {
            value == null -> put(StockMovementField.QUANTITY, AppError.QUANTITY_INVALID)
            kind == StockMovementKind.OUT && value > current ->
                put(StockMovementField.QUANTITY, AppError.STOCK_INSUFFICIENT)
            kind == StockMovementKind.ADJUSTMENT && value.compareTo(current) == 0 ->
                put(StockMovementField.QUANTITY, AppError.QUANTITY_UNCHANGED)
        }
        if (kind == StockMovementKind.ADJUSTMENT && comment.isBlank()) {
            put(StockMovementField.COMMENT, AppError.REASON_REQUIRED)
        }
    }

    fun parsedQuantity(): BigDecimal? =
        parseQuantity(quantity, unit, zeroAllowed = kind == StockMovementKind.ADJUSTMENT)

    /** How the phone shows it until the server's version arrives. Null when it changes nothing. */
    fun preview(current: BigDecimal): Triple<Direction, BigDecimal, BigDecimal>? {
        val value = parsedQuantity() ?: return null
        val change = when (kind) {
            StockMovementKind.IN -> value
            StockMovementKind.OUT -> value.negate()
            StockMovementKind.ADJUSTMENT -> value - current
        }
        if (change.signum() == 0) return null
        val direction = if (change.signum() > 0) Direction.IN else Direction.OUT
        return Triple(direction, change.abs(), current + change)
    }
}

enum class StockMovementField { QUANTITY, DATE, COMMENT }

enum class StockChangeAction { CREATE, UPDATE, ARCHIVE }

/** A line of the villa's history about the stock: a product or one of its movements. */
data class StockChange(
    val id: String,
    /** Set for a product created, changed or archived. */
    val itemId: String?,
    /** Set for a movement recorded. */
    val movementId: String?,
    val action: StockChangeAction,
    val author: String,
    val at: Instant,
    /** Set for the products of a purchase received. */
    val receptionId: String? = null,
    /** Set for a line of the shopping list added, or taken off when [shoppingCancelled]. */
    val shoppingId: String? = null,
    val shoppingCancelled: Boolean = false
)

/** A product received with a purchase, and how many. No price: the expense holds the money. */
@Serializable
data class PurchaseLine(
    val itemId: String,
    val itemName: String,
    val unit: StockUnit,
    val quantity: String = "",
    /** The line of the shopping list this settles, if any. */
    val shoppingItemId: String? = null
) {
    /** Null unless something is received, in the unit's steps. */
    fun parsed(): BigDecimal? = parseQuantity(quantity, unit, zeroAllowed = false)
}

/** Null when every line holds a quantity. */
fun List<PurchaseLine>.error(): AppError? = when {
    isEmpty() -> AppError.LINES_REQUIRED
    any { it.parsed() == null } -> AppError.QUANTITY_INVALID
    else -> null
}

/** Products bought with an expense already entered. Works offline; no money moves. */
@Serializable
data class StockReceptionForm(
    val operationId: String,
    val expenseId: String,
    val expenseTitle: String,
    val date: String,
    val lines: List<PurchaseLine> = emptyList(),
    val note: String = ""
) {
    fun errors(today: LocalDate): Map<StockReceptionField, AppError> = buildMap {
        lines.error()?.let { put(StockReceptionField.LINES, it) }
        if (LocalDate.parse(date) > today) put(StockReceptionField.DATE, AppError.DATE_IN_FUTURE)
    }
}

enum class StockReceptionField { LINES, DATE }

/** The entries a purchase adds, as the phone sees them before the server answers. */
fun StockData.plusReception(
    lines: List<PurchaseLine>,
    date: LocalDate,
    expenseId: String?,
    operationId: String,
    author: String,
    createdAt: Instant,
    local: LocalState
): StockData {
    // The server's version arrived: the phone's own guess goes.
    if (movements.any { it.operationId == operationId }) return this
    val added = lines.mapNotNull { line ->
        val quantity = line.parsed() ?: return@mapNotNull null
        if (item(line.itemId) == null) return@mapNotNull null
        line to quantity
    }
    var result = this
    added.forEachIndexed { index, (line, quantity) ->
        val before = result.quantity(line.itemId)
        result = result.copy(
            movements = result.movements + StockMovement(
                id = "$operationId-$index",
                itemId = line.itemId,
                kind = StockMovementKind.IN,
                reason = StockReason.PURCHASE,
                direction = Direction.IN,
                quantity = quantity,
                before = before,
                after = before + quantity,
                date = date,
                comment = null,
                author = author,
                createdAt = createdAt,
                fromReception = true,
                expenseId = expenseId,
                local = local
            )
        )
    }
    return result
}
