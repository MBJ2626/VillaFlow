package tn.villaflow.app.domain

import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a person enters, as typed: a refused one opens its form again. Stored, so the names must stay. */
@Serializable
sealed interface NewOperation {
    val operationId: String
    val receipts: List<DraftReceipt>

    @Serializable
    @SerialName("expense")
    data class OfExpense(val form: ExpenseForm) : NewOperation {
        override val operationId get() = form.operationId
        override val receipts get() = form.receipts
    }

    @Serializable
    @SerialName("movement")
    data class OfMovement(val form: CashForm) : NewOperation {
        override val operationId get() = form.operationId
        override val receipts get() = form.receipts
    }

    @Serializable
    @SerialName("stock_movement")
    data class OfStockMovement(val form: StockMovementForm) : NewOperation {
        override val operationId get() = form.operationId
        override val receipts get() = emptyList<DraftReceipt>()
    }

    @Serializable
    @SerialName("stock_count")
    data class OfStockCount(val form: StockCountForm) : NewOperation {
        override val operationId get() = form.operationId
        override val receipts get() = emptyList<DraftReceipt>()
    }

    @Serializable
    @SerialName("stock_reception")
    data class OfStockReception(val form: StockReceptionForm) : NewOperation {
        override val operationId get() = form.operationId
        override val receipts get() = emptyList<DraftReceipt>()
    }

    @Serializable
    @SerialName("shopping_item")
    data class OfShoppingItem(val form: ShoppingForm) : NewOperation {
        override val operationId get() = form.operationId
        override val receipts get() = emptyList<DraftReceipt>()
    }

    @Serializable
    @SerialName("reimbursement")
    data class OfReimbursement(val form: ReimbursementForm) : NewOperation {
        override val operationId get() = form.operationId
        override val receipts get() = form.receipts
    }
}

/** Only the server's answer makes an operation [SYNCED] or [REFUSED]. */
enum class QueueState { PENDING, SYNCED, REFUSED }

data class QueuedOperation(
    val operation: NewOperation,
    val villaId: String,
    /** Who entered it: nobody else sends it. */
    val userId: String,
    val createdAt: Instant,
    val state: QueueState = QueueState.PENDING,
    val error: AppError? = null,
    /** Answers that say neither yes nor no. */
    val attempts: Int = 0
) {
    val id: String get() = operation.operationId
}

/** What the phone shows before the server's own version arrives. Null for that version. */
enum class LocalState { WAITING, SENT }
