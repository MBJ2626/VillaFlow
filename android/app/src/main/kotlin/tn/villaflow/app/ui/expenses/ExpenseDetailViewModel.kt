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
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.ui.operations.OperationDetailViewModel

data class FiledExpense(val expense: Expense, val categories: List<Category>)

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
        data.details(it.id, FiledExpense(it, data.categories), it.local)
    }

    override suspend fun cancel(id: String, reason: String) = expenses.void(id, reason)
}
