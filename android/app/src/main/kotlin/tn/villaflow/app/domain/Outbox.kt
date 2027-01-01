package tn.villaflow.app.domain

import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val MAX_UNCLEAR_ANSWERS = 5

/** One operation to the server. Sending it again is harmless. */
class OperationSender @Inject constructor(
    private val expenses: ExpenseRepository,
    private val cash: CashRepository,
    private val advances: AdvanceRepository,
    private val stock: StockRepository,
    private val receipts: ReceiptQueue
) {
    suspend fun send(villaId: String, operation: NewOperation) {
        val id = operation.operationId
        val reference =
            when (operation) {
                is NewOperation.OfExpense -> {
                    val content = operation.form.content() ?: throw AppException(AppError.AMOUNT_INVALID)
                    val lines = operation.form.stock
                    val settles = operation.form.settles
                    val saved =
                        if (lines.isEmpty() && settles.isEmpty()) {
                            expenses.saveNew(villaId, content, id)
                        } else {
                            // Same promise as saveNew: a queued purchase corrected since is updated.
                            val first = stock.purchase(villaId, content, lines, id, settles)
                            if (first.content == content ||
                                first.version > 1
                            ) {
                                first
                            } else {
                                expenses.update(first, content)
                            }
                        }
                    OperationRef(OperationType.EXPENSE, saved.id)
                }
                is NewOperation.OfMovement -> {
                    val content = operation.form.content() ?: throw AppException(AppError.AMOUNT_INVALID)
                    OperationRef(OperationType.CASHBOX_TRANSACTION, cash.saveNew(villaId, content, id).id)
                }
                is NewOperation.OfStockMovement -> return stock.record(operation.form)
                is NewOperation.OfStockCount -> return stock.count(villaId, operation.form)
                is NewOperation.OfStockReception -> return stock.receive(operation.form)
                is NewOperation.OfShoppingItem -> return stock.addShopping(villaId, operation.form)
                is NewOperation.OfReimbursement -> {
                    val (content, parts) = operation.form.content() to operation.form.allocations()
                    OperationRef(
                        OperationType.REIMBURSEMENT,
                        advances.saveNew(villaId, content, parts, id).id
                    )
                }
            }
        receipts.add(villaId, reference, operation.receipts)
    }
}

/** Sends what is entered, at once or when the network allows it, always in the order it was entered. */
@Singleton
class Outbox @Inject constructor(
    private val store: VillaStore,
    private val sender: OperationSender,
    private val files: ReceiptFiles,
    private val connectivity: Connectivity,
    private val background: BackgroundSender,
    private val session: SessionStore,
    private val clock: Clock
) {
    private val sending = Mutex()

    /** True once the server accepted, false when the operation waits. Throws when the server refused. */
    suspend fun create(operation: NewOperation): Boolean {
        val (villa, me) = ready() ?: throw AppException(AppError.NOT_AUTHENTICATED)
        val queued = QueuedOperation(operation, villa.id, me.userId, clock.instant())
        val sent = connectivity.online.value && sending.withLock { sendWaiting() == null && sendNow(queued) }
        if (!sent) {
            files.keep(operation.receipts)
            store.enqueue(queued)
            background.schedule()
        }
        return sent
    }

    private suspend fun sendNow(queued: QueuedOperation): Boolean = try {
        sender.send(queued.villaId, queued.operation)
        // Shown until the next reading brings the server's version.
        store.enqueue(queued.copy(state = QueueState.SYNCED))
        true
    } catch (e: AppException) {
        if (!e.error.isTemporary) throw e
        false
    }

    /** What stopped the sending, or null when nothing waits any more. */
    suspend fun send(): AppError? = sending.withLock { sendWaiting() }

    private suspend fun sendWaiting(): AppError? {
        val userId = ready()?.me?.userId ?: return null
        store.waiting(userId).forEach { queued ->
            // Someone else may have signed in meanwhile: their session must not carry my operations.
            if (ready()?.me?.userId != userId) return null
            try {
                sender.send(queued.villaId, queued.operation)
                store.update(queued.copy(state = QueueState.SYNCED))
            } catch (e: AppException) {
                if (e.error.isTemporary) return e.error
                val attempts = queued.attempts + 1
                if (e.error == AppError.UNKNOWN && attempts < MAX_UNCLEAR_ANSWERS) {
                    store.update(queued.copy(attempts = attempts))
                    return e.error
                }
                store.update(queued.copy(state = QueueState.REFUSED, error = e.error, attempts = attempts))
            }
        }
        return null
    }

    /** The reason may be gone: the cashbox was topped up, for instance. */
    suspend fun retry(queued: QueuedOperation) {
        store.update(queued.copy(state = QueueState.PENDING, error = null, attempts = 0))
        background.schedule()
    }

    suspend fun delete(queued: QueuedOperation) {
        store.remove(queued.id)
        queued.operation.receipts.forEach(files::discard)
    }

    private fun ready() = session.state.value as? SessionState.Ready
}
