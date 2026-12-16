package tn.villaflow.app.ui.expenses

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CategoryRepository
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationRepository
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.ui.operations.OperationDetailViewModel

data class FiledExpense(val expense: Expense, val categories: List<Category>)

@HiltViewModel
class ExpenseDetailViewModel @Inject constructor(
    private val expenses: ExpenseRepository,
    private val categories: CategoryRepository,
    operations: OperationRepository,
    files: ReceiptFiles,
    queue: ReceiptQueue,
    session: SessionStore,
    saved: SavedStateHandle
) : OperationDetailViewModel<FiledExpense>(
    OperationRef(OperationType.EXPENSE, checkNotNull(saved[ExpenseFormViewModel.EXPENSE_ID])),
    operations,
    files,
    queue,
    session
) {
    private val expenseId: String = checkNotNull(saved[ExpenseFormViewModel.EXPENSE_ID])

    override suspend fun read(villaId: String) = coroutineScope {
        val names = async { categories.categories(villaId) }
        FiledExpense(expenses.expense(expenseId), names.await())
    }

    override suspend fun cancel(reason: String) = expenses.void(expenseId, reason)
}
