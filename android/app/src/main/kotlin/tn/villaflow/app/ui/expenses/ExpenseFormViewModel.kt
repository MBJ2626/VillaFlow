package tn.villaflow.app.ui.expenses

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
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
import kotlinx.serialization.json.Json
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CategoryRepository
import tn.villaflow.app.domain.DraftReceipt
import tn.villaflow.app.domain.ExpenseField
import tn.villaflow.app.domain.ExpenseForm
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SavedExpense
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.domain.saveNew
import tn.villaflow.app.ui.SubmitViewModel

/** What the form offers to choose from. */
data class FormChoices(
    val categories: List<Category>,
    val cashBalance: BigDecimal,
    val hasManager: Boolean,
    /** Recent titles, each with the last category it was filed under. */
    val titles: Map<String, String>,
    val suppliers: List<String>
)

data class ExpenseFormState(
    val form: ExpenseForm,
    val isNew: Boolean,
    val choices: FormChoices? = null,
    val loadError: AppError? = null,
    val original: SavedExpense? = null,
    val fieldErrors: Map<ExpenseField, AppError> = emptyMap(),
    val importing: Boolean = false,
    val receiptError: AppError? = null,
    val touched: Boolean = false
) {
    val lacksCash: Boolean
        get() = choices != null && form.exceedsCash(choices.cashBalance, original?.content)
}

/** Creates an expense, or edits the one whose id is in the route. */
@HiltViewModel
class ExpenseFormViewModel @Inject constructor(
    private val expenses: ExpenseRepository,
    private val categories: CategoryRepository,
    private val villas: VillaRepository,
    private val files: ReceiptFiles,
    private val queue: ReceiptQueue,
    private val session: SessionStore,
    clock: Clock,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    private val expenseId: String? = saved[EXPENSE_ID]
    private val restored = saved.get<String>(FORM)?.let { Json.decodeFromString<ExpenseForm>(it) }
    private val mutableState =
        MutableStateFlow(
            ExpenseFormState(
                form = restored ?: ExpenseForm(UUID.randomUUID().toString(), LocalDate.now(clock).toString()),
                isNew = expenseId == null,
                touched = restored != null
            )
        )
    val state: StateFlow<ExpenseFormState> = mutableState.asStateFlow()
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        val villaId = session.villa?.id ?: return
        loading?.cancel()
        mutableState.update { it.copy(loadError = null) }
        loading =
            viewModelScope.launch {
                try {
                    loadAll(villaId)
                } catch (e: AppException) {
                    mutableState.update { it.copy(loadError = e.error) }
                }
            }
    }

    private suspend fun loadAll(villaId: String) = coroutineScope {
        val all = async { categories.categories(villaId) }
        val balance = async { expenses.cashBalance(villaId) }
        val members = async { villas.overview(villaId) }
        val recent = async { expenses.recent(villaId) }
        if (expenseId != null) loadOriginal(expenseId)

        val choices =
            FormChoices(
                // An expense keeps its category even after it was deactivated.
                categories = all.await().filter { it.isActive || it.id == state.value.form.categoryId },
                cashBalance = balance.await(),
                hasManager = members.await().manager != null,
                titles = recent.await().distinctBy { it.title }.associate { it.title to it.categoryId },
                suppliers = recent.await().mapNotNull { it.supplier }.distinct()
            )
        val me = (session.state.value as? SessionState.Ready)?.me?.userId
        val usual = recent.await().firstOrNull { it.authorId == me }?.categoryId
        mutableState.update { state ->
            val category =
                state.form.categoryId ?: usual?.takeIf { id -> choices.categories.any { it.id == id } }
            state.copy(choices = choices, form = state.form.copy(categoryId = category))
        }
    }

    /** Shows the server's version, unless the same version is already being edited. */
    private suspend fun loadOriginal(id: String) {
        val expense = expenses.expense(id)
        if (expense.voiding != null) throw AppException(AppError.ALREADY_VOIDED)
        val original = SavedExpense(expense.id, expense.content, expense.version)
        val editingSince: Int? = saved[VERSION]
        mutableState.update {
            if (editingSince == original.version && it.touched) {
                it.copy(original = original)
            } else {
                it.copy(
                    original = original,
                    form = ExpenseForm.of(
                        original.content,
                        it.form.operationId
                    ).copy(receipts = it.form.receipts),
                    fieldErrors = emptyMap(),
                    touched = it.form.receipts.isNotEmpty()
                )
            }
        }
        saved[VERSION] = original.version
        keep()
        if (editingSince != null && editingSince != original.version) reject(AppError.VERSION_CONFLICT)
    }

    fun edit(change: ExpenseForm.() -> ExpenseForm) {
        mutableState.update { state ->
            val form = state.form.change()
            // A corrected field stops complaining; new errors wait for the next attempt.
            val remaining = state.fieldErrors.filterKeys { it in form.errors() }
            state.copy(form = form, fieldErrors = remaining, touched = true)
        }
        keep()
    }

    /** A suggested title comes with its usual category, unless that one was deactivated. */
    fun useTitle(title: String) {
        val choices = state.value.choices ?: return
        val category = choices.titles[title]?.takeIf { id -> choices.categories.any { it.id == id } }
        edit { copy(title = title, categoryId = category ?: categoryId) }
    }

    fun addReceipts(uris: List<String>) {
        if (uris.isEmpty()) return
        mutableState.update { it.copy(importing = true, receiptError = null) }
        viewModelScope.launch {
            uris.forEach { uri ->
                try {
                    val receipt = files.import(uri)
                    edit { copy(receipts = receipts + receipt) }
                } catch (e: AppException) {
                    mutableState.update { it.copy(receiptError = e.error) }
                }
            }
            mutableState.update { it.copy(importing = false) }
        }
    }

    fun newPhoto() = files.newPhoto()

    fun noCamera() = mutableState.update { it.copy(receiptError = AppError.NO_CAMERA) }

    fun removeReceipt(receipt: DraftReceipt) {
        files.discard(receipt)
        edit { copy(receipts = receipts - receipt) }
    }

    fun fileOf(receipt: DraftReceipt) = files.draft(receipt)

    fun submit() {
        val villaId = session.villa?.id ?: return
        val (form, _, _, _, original) = state.value
        if (state.value.importing || (expenseId != null && original == null)) return
        val content =
            form.content() ?: return mutableState.update { it.copy(fieldErrors = form.errors()) }
        send {
            try {
                val result =
                    if (original != null) {
                        expenses.update(original, content)
                    } else {
                        expenses.saveNew(villaId, content, form.operationId)
                    }
                queue.add(villaId, result.id, form.receipts)
            } catch (e: AppException) {
                when (e.error) {
                    AppError.VERSION_CONFLICT -> loadOriginal(original?.id ?: throw e)
                    AppError.INSUFFICIENT_CASH -> refreshBalance(villaId)
                    else -> Unit
                }
                throw e
            }
        }
    }

    /** Leaving without saving. */
    fun discard() {
        state.value.form.receipts.forEach(files::discard)
    }

    private suspend fun refreshBalance(villaId: String) {
        val balance = expenses.cashBalance(villaId)
        mutableState.update { it.copy(choices = it.choices?.copy(cashBalance = balance)) }
    }

    private fun keep() {
        saved[FORM] = Json.encodeToString(state.value.form)
    }

    companion object {
        /** Name of the route argument. */
        const val EXPENSE_ID = "expenseId"
        private const val FORM = "form"
        private const val VERSION = "version"
    }
}
