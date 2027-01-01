package tn.villaflow.app.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

data class LoggedChange(val id: String, val operation: OperationRef, val change: Change)

/** The villa as last read from the server. */
data class VillaSnapshot(
    val members: List<Member>,
    val pendingInvitation: SentInvitation?,
    /** In display order, deactivated ones included: old expenses still use them. */
    val categories: List<Category>,
    val expenses: List<Expense>,
    val movements: List<CashMovement>,
    /** Without those of cancelled expenses. */
    val advances: List<Advance>,
    val reimbursements: List<Reimbursement>,
    val changes: List<LoggedChange>,
    /** By operation, oldest first. */
    val comments: Map<String, List<Comment>>,
    val receipts: Map<String, List<Receipt>>,
    /** Of the signed-in person, latest first. */
    val notifications: List<Notification>,
    val readAt: Instant,
    /** The last one published. Null until the server knows one. */
    val rate: ExchangeRate? = null,
    val stock: StockData = StockData(),
    val stockChanges: List<StockChange> = emptyList(),
    val prep: PrepData = PrepData(),
    val prepChanges: List<PrepChange> = emptyList()
) {
    val operationIds: Set<String>
        get() =
            buildSet {
                expenses.mapNotNullTo(this) { it.operationId }
                movements.mapNotNullTo(this) { it.operationId }
                reimbursements.mapNotNullTo(this) { it.operationId }
                stock.movements.mapNotNullTo(this) { it.operationId }
            }
}

/**
 * What every screen shows: the last reading plus what was entered on this phone since. The money of a
 * waiting operation has already changed hands, so it counts. A refused one does not.
 */
data class VillaData(
    val overview: VillaOverview,
    val categories: List<Category>,
    /** Latest first. */
    val expenses: List<Expense>,
    val movements: List<CashMovement>,
    val advances: List<Advance>,
    /** Latest first. */
    val reimbursements: List<Reimbursement>,
    val changes: List<LoggedChange>,
    val comments: Map<String, List<Comment>>,
    val receipts: Map<String, List<Receipt>>,
    /** Of the signed-in person, latest first. */
    val notifications: List<Notification>,
    /** Waiting or refused, in the order they were entered. */
    val queue: List<QueuedOperation>,
    val readAt: Instant,
    /** The last one published, for what is true today: balances and what is due. */
    val rate: ExchangeRate? = null,
    val stock: StockData = StockData(),
    val stockChanges: List<StockChange> = emptyList(),
    val prep: PrepData = PrepData(),
    val prepChanges: List<PrepChange> = emptyList()
) {
    val waiting: List<QueuedOperation> get() = queue.filter { it.state == QueueState.PENDING }
    val refused: List<QueuedOperation> get() = queue.filter { it.state == QueueState.REFUSED }
    val cashBalance: BigDecimal get() = movements.totals().balance

    // An operation entered here keeps its screen when the server's id replaces the phone's.
    fun expense(id: String) = expenses.firstOrNull { it.id == id || it.operationId == id }

    fun movement(id: String) = movements.firstOrNull { it.id == id || it.operationId == id }

    fun reimbursement(id: String) = reimbursements.firstOrNull { it.id == id || it.operationId == id }
}

fun VillaSnapshot.with(queue: List<QueuedOperation>): VillaData {
    val known = operationIds
    val unknown = queue.filterNot { it.id in known }
    val start =
        VillaData(
            overview =
            VillaOverview(
                members,
                pendingInvitation,
                movements.any { it.content.type == MovementType.OPENING_BALANCE && !it.isVoided }
            ),
            categories = categories,
            expenses = expenses,
            movements = movements,
            advances = advances,
            reimbursements = reimbursements,
            changes = changes,
            comments = comments,
            receipts = receipts,
            notifications = notifications,
            queue = unknown.filter { it.state != QueueState.SYNCED },
            readAt = readAt,
            rate = rate,
            stock = stock,
            stockChanges = stockChanges,
            prep = prep,
            prepChanges = prepChanges
        )
    val data = unknown.filter { it.state != QueueState.REFUSED }.fold(start, VillaData::plus)
    return data.copy(
        expenses = data.expenses.latestFirst(),
        reimbursements = data.reimbursements.latestFirst()
    ).withEveryRate()
}

/** Until the server freezes a rate, the last known one stands for it. */
private fun VillaData.withEveryRate(): VillaData {
    val last = rate?.dinars ?: return this
    return copy(
        expenses = expenses.map { if (it.rate == null) it.copy(rate = last) else it },
        movements = movements.map { if (it.rate == null) it.copy(rate = last) else it },
        advances = advances.map { if (it.rate == null) it.copy(rate = last) else it },
        reimbursements = reimbursements.map { if (it.rate == null) it.copy(rate = last) else it }
    )
}

private fun VillaData.plus(queued: QueuedOperation): VillaData {
    val local = if (queued.state == QueueState.PENDING) LocalState.WAITING else LocalState.SENT
    val author = overview.members.firstOrNull { it.userId == queued.userId }?.name.orEmpty()
    return when (val operation = queued.operation) {
        is NewOperation.OfExpense -> plusExpense(operation, queued, author, local)
        is NewOperation.OfMovement -> {
            val content = operation.form.content() ?: return this
            copy(movements = movements + queued.movement(content, author, local))
        }
        is NewOperation.OfReimbursement -> plusReimbursement(operation, queued, author, local)
        is NewOperation.OfStockMovement ->
            plusStockMovement(operation.form, queued.id, queued.createdAt, author, local)
        is NewOperation.OfStockCount ->
            operation.form.movements().fold(this) { data, form ->
                data.plusStockMovement(form, form.operationId, queued.createdAt, author, local)
            }
        is NewOperation.OfShoppingItem ->
            copy(stock = stock.plusShopping(operation.form, author, queued.createdAt, local))
        is NewOperation.OfStockReception -> {
            val form = operation.form
            copy(
                stock = stock.plusReception(
                    form.lines,
                    LocalDate.parse(form.date),
                    form.expenseId,
                    queued.id,
                    author,
                    queued.createdAt,
                    local
                )
            )
        }
    }
}

private fun VillaData.plusExpense(
    operation: NewOperation.OfExpense,
    queued: QueuedOperation,
    author: String,
    local: LocalState
): VillaData {
    val content = operation.form.content() ?: return this
    val expense =
        Expense(
            id = queued.id,
            content = content,
            version = 0,
            authorId = queued.userId,
            authorName = author,
            createdAt = queued.createdAt,
            voiding = null,
            receiptCount = operation.receipts.size,
            operationId = queued.id,
            local = local
        )
    val added =
        copy(
            expenses = expenses + expense,
            stock = stock.plusReception(
                operation.form.stock,
                content.date,
                queued.id,
                queued.id,
                author,
                queued.createdAt,
                local
            ).settling(
                operation.form.stock.mapNotNull { it.shoppingItemId } +
                    operation.form.settles.map { it.shoppingItemId }
            )
        )
    return when (content.source) {
        FundingSource.CASHBOX -> {
            val out =
                MovementContent(MovementType.EXPENSE, Direction.OUT, content.amount, content.date, null)
            val origin = OperationRef(OperationType.EXPENSE, queued.id)
            added.copy(
                movements = movements + queued.movement(out, author, local, origin, content.title)
            )
        }
        FundingSource.MANAGER_PERSONAL ->
            added.copy(
                advances = advances +
                    Advance(
                        id = queued.id,
                        expenseId = queued.id,
                        title = content.title,
                        date = content.date,
                        createdAt = queued.createdAt,
                        managerName = overview.manager?.name.orEmpty(),
                        amount = content.amount,
                        reimbursed = ZERO_AMOUNT,
                        local = local
                    )
            )
        FundingSource.OWNER_DIRECT -> added
    }
}

private fun VillaData.plusReimbursement(
    operation: NewOperation.OfReimbursement,
    queued: QueuedOperation,
    author: String,
    local: LocalState
): VillaData {
    val content = operation.form.content()
    val paid = operation.form.allocations()
    val reimbursement =
        Reimbursement(
            id = queued.id,
            content = content,
            version = 0,
            authorId = queued.userId,
            authorName = author,
            createdAt = queued.createdAt,
            voidReason = null,
            parts =
            advances.mapNotNull { advance ->
                paid[advance.id]?.let { ReimbursementPart(advance.id, advance.expenseId, advance.title, it) }
            },
            operationId = queued.id,
            local = local
        )
    val origin = OperationRef(OperationType.REIMBURSEMENT, queued.id)
    val out = MovementContent(MovementType.REIMBURSEMENT, Direction.OUT, content.amount, content.date, null)
    return copy(
        reimbursements = reimbursements + reimbursement,
        advances =
        advances.map { advance ->
            paid[advance.id]?.let { advance.copy(reimbursed = advance.reimbursed + it) } ?: advance
        },
        movements =
        if (content.source == FundingSource.CASHBOX) {
            movements + queued.movement(out, author, local, origin)
        } else {
            movements
        }
    )
}

private fun QueuedOperation.movement(
    content: MovementContent,
    author: String,
    local: LocalState,
    origin: OperationRef? = null,
    originTitle: String? = null
) = CashMovement(
    id = id,
    content = content,
    version = 0,
    authorId = userId,
    authorName = author,
    createdAt = createdAt,
    voidReason = null,
    origin = origin,
    originTitle = originTitle,
    isReversal = false,
    operationId = id,
    local = local
)

private fun VillaData.plusStockMovement(
    form: StockMovementForm,
    id: String,
    createdAt: Instant,
    author: String,
    local: LocalState
): VillaData {
    // The server's version arrived: the phone's own guess goes.
    if (stock.movements.any { it.operationId == id }) return this
    val before = stock.quantity(form.itemId)
    val (direction, quantity, after) = form.preview(before) ?: return this
    val movement =
        StockMovement(
            id = id,
            itemId = form.itemId,
            kind = form.kind,
            reason = form.reason,
            direction = direction,
            quantity = quantity,
            before = before,
            after = after,
            date = LocalDate.parse(form.date),
            comment = form.comment.trim().ifEmpty { null },
            author = author,
            createdAt = createdAt,
            local = local
        )
    return copy(stock = stock.copy(movements = stock.movements + movement))
}
