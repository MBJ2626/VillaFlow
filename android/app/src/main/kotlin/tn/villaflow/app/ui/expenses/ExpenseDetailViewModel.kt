package tn.villaflow.app.ui.expenses

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CommentRepository
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockMovement
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.ui.operations.OperationDetailViewModel

data class FiledExpense(
    val expense: Expense,
    val categories: List<Category>,
    /** The products this purchase brought into the stock. */
    val received: List<StockMovement> = emptyList(),
    val stock: StockData = StockData()
) {
    /** Products can still be added: the server has it, it stands, and something is followed. */
    val canReceive: Boolean
        get() = expense.voiding == null && expense.local == null && stock.items.any { !it.isArchived }
}

@HiltViewModel
class ExpenseDetailViewModel @Inject constructor(
    private val expenses: ExpenseRepository,
    villa: CurrentVilla,
    comments: CommentRepository,
    files: ReceiptFiles,
    queue: ReceiptQueue,
    sync: Synchronizer,
    session: SessionStore,
    clock: Clock,
    saved: SavedStateHandle
) : OperationDetailViewModel<FiledExpense>(
    checkNotNull(saved[ExpenseFormViewModel.EXPENSE_ID]),
    OperationType.EXPENSE,
    villa,
    comments,
    files,
    queue,
    sync,
    session,
    clock
) {
    override fun detailsIn(data: VillaData, id: String) = data.expense(id)?.let {
        data.details(
            it.id,
            FiledExpense(
                it,
                data.categories,
                data.stock.movements.filter { m ->
                    m.reversesId == null && (m.expenseId == it.id || m.expenseId == it.operationId)
                },
                data.stock
            ),
            it.local
        )
    }

    override suspend fun cancel(id: String, reason: String) = expenses.void(id, reason)
}
