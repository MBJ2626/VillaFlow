package tn.villaflow.app.ui.expenses

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CategoryRepository
import tn.villaflow.app.domain.Change
import tn.villaflow.app.domain.Comment
import tn.villaflow.app.domain.Expense
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.PendingReceipt
import tn.villaflow.app.domain.Receipt
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.ui.SubmitViewModel

data class ExpenseDetails(
    val expense: Expense,
    val categories: List<Category>,
    val receipts: List<Receipt>,
    val history: List<Change>,
    val comments: List<Comment>
)

data class ExpenseDetailState(
    val details: ExpenseDetails? = null,
    val pending: List<PendingReceipt> = emptyList(),
    val error: AppError? = null
)

@HiltViewModel
class ExpenseDetailViewModel @Inject constructor(
    private val expenses: ExpenseRepository,
    private val categories: CategoryRepository,
    private val files: ReceiptFiles,
    private val queue: ReceiptQueue,
    private val session: SessionStore,
    saved: SavedStateHandle
) : SubmitViewModel() {
    private val expenseId: String = checkNotNull(saved[ExpenseFormViewModel.EXPENSE_ID])
    private val mutableState = MutableStateFlow(ExpenseDetailState())
    val state: StateFlow<ExpenseDetailState> = mutableState.asStateFlow()
    private var loading: Job? = null
    private var commentId = UUID.randomUUID().toString()

    init {
        viewModelScope.launch {
            queue.pending(expenseId).collect { pending ->
                val arrived = state.value.pending.any { before ->
                    pending.none { it.receipt == before.receipt }
                }
                mutableState.update { it.copy(pending = pending) }
                if (arrived) load()
            }
        }
    }

    fun load() {
        loading?.cancel()
        loading =
            viewModelScope.launch {
                try {
                    val details = read()
                    mutableState.update { it.copy(details = details, error = null) }
                } catch (e: AppException) {
                    mutableState.update { it.copy(error = e.error) }
                }
            }
    }

    private suspend fun read(): ExpenseDetails = coroutineScope {
        val villaId = session.villa?.id ?: throw AppException(AppError.NOT_A_MEMBER)
        val expense = async { expenses.expense(expenseId) }
        val names = async { categories.categories(villaId) }
        val receipts = async { expenses.receipts(expenseId) }
        val history = async { expenses.history(expenseId) }
        val comments = async { expenses.comments(expenseId) }
        ExpenseDetails(expense.await(), names.await(), receipts.await(), history.await(), comments.await())
    }

    /** Null when the receipt cannot be fetched now. */
    suspend fun open(receipt: Receipt): File? = try {
        files.open(receipt)
    } catch (_: AppException) {
        null
    }

    fun retryUploads() = queue.retry(expenseId)

    fun void(reason: String) {
        if (reason.isBlank()) return reject(AppError.REASON_REQUIRED)
        send {
            expenses.void(expenseId, reason.trim())
            load()
        }
    }

    fun comment(body: String, onSent: () -> Unit) {
        val villaId = session.villa?.id ?: return
        if (body.isBlank()) return
        send {
            // The same id until it is accepted: sending again cannot post it twice.
            expenses.addComment(villaId, expenseId, commentId, body.trim())
            commentId = UUID.randomUUID().toString()
            onSent()
            load()
        }
    }
}
