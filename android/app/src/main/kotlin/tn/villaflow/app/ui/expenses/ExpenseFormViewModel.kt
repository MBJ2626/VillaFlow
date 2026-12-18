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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.ExpenseForm
import tn.villaflow.app.domain.ExpenseRepository
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.OperationField
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.PurchaseLine
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.ReceiptQueue
import tn.villaflow.app.domain.SavedExpense
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.VillaData
import tn.villaflow.app.domain.boughtLines
import tn.villaflow.app.domain.searchable
import tn.villaflow.app.ui.SubmitViewModel
import tn.villaflow.app.ui.operations.ReceiptDrafts
import tn.villaflow.app.ui.operations.RefusedEdit

/** What the form offers to choose from. */
data class FormChoices(
    val categories: List<Category>,
    val cashBalance: BigDecimal,
    val hasManager: Boolean,
    /** Recent titles, each with the last category it was filed under. */
    val titles: Map<String, String>,
    /** By title (accents and case aside), the category of its first expense, voided ones aside. */
    val firstCategories: Map<String, String> = emptyMap(),
    val suppliers: List<String>,
    /** Products a purchase can bring in. */
    val stock: StockData = StockData()
)

data class ExpenseFormState(
    val form: ExpenseForm,
    val isNew: Boolean,
    val choices: FormChoices? = null,
    val loadError: AppError? = null,
    val original: SavedExpense? = null,
    val fieldErrors: Map<OperationField, AppError> = emptyMap(),
    val touched: Boolean = false,
    /** Once saved: false when it waits for the network. */
    val sent: Boolean = true
) {
    val lacksCash: Boolean
        get() = choices != null && form.exceedsCash(choices.cashBalance, original?.content)
}

/** Creates an expense, edits the one whose id is in the route, or corrects one the server refused. */
@HiltViewModel
class ExpenseFormViewModel @Inject constructor(
    private val expenses: ExpenseRepository,
    private val villa: CurrentVilla,
    private val sync: Synchronizer,
    files: ReceiptFiles,
    private val queue: ReceiptQueue,
    private val session: SessionStore,
    clock: Clock,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    private val expenseId: String? = saved[EXPENSE_ID]
    private val refused = RefusedEdit(saved[RefusedEdit.QUEUED_ID], sync, files)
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
    val drafts =
        ReceiptDrafts(files, viewModelScope, refused::receiptIds) { change ->
            edit { copy(receipts = change(receipts)) }
        }
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        loading?.cancel()
        mutableState.update { it.copy(loadError = null) }
        loading =
            viewModelScope.launch {
                try {
                    val operation = refused.read() as NewOperation.OfExpense?
                    if (operation != null && !state.value.touched) {
                        mutableState.update { it.copy(form = operation.form) }
                    }
                    if (expenseId != null) loadOriginal(expenseId)
                    // A new expense can be typed before the villa was ever read.
                    if (expenseId == null) sync.villa()
                } catch (e: AppException) {
                    mutableState.update { it.copy(loadError = e.error) }
                }
                villa.data.filterNotNull().collect(::offer)
            }
    }

    private fun offer(data: VillaData) {
        val me = (session.state.value as? SessionState.Ready)?.me?.userId
        mutableState.update { state ->
            val choices =
                FormChoices(
                    // An expense keeps its category even after it was deactivated.
                    categories =
                    data.categories.filter { it.isActive || it.id == state.form.categoryId },
                    cashBalance = data.cashBalance,
                    hasManager = data.overview.manager != null,
                    titles =
                    data.expenses
                        .map { it.content }
                        .distinctBy { it.title }
                        .associate { it.title to it.categoryId },
                    firstCategories =
                    data.expenses
                        .filter { it.voiding == null }
                        .asReversed()
                        .distinctBy { it.content.title.trim().searchable() }
                        .associate { it.content.title.trim().searchable() to it.content.categoryId },
                    suppliers = data.expenses.mapNotNull { it.content.supplier }.distinct(),
                    stock = data.stock
                )
            val usual = data.expenses.firstOrNull { it.authorId == me }?.content?.categoryId
            val category =
                state.form.categoryId ?: usual?.takeIf { id -> choices.categories.any { it.id == id } }
            state.copy(choices = choices, form = withPreset(state.form.copy(categoryId = category), data))
        }
    }

    /** Opened from a product: the purchase starts with it, named after it. Once only. */
    private fun withPreset(form: ExpenseForm, data: VillaData): ExpenseForm {
        if (saved.get<Boolean>(PRESET_DONE) == true) return form
        if (saved.get<Boolean>(FROM_SHOPPING) == true) return withBasket(form, data)
        val itemId = saved.get<String>(STOCK_ITEM_ID) ?: return form
        val item = data.stock.item(itemId)?.takeIf { !it.isArchived } ?: return form
        saved[PRESET_DONE] = true
        if (form.stock.any { it.itemId == itemId }) return form
        return form.copy(
            title = form.title.ifBlank { item.name },
            stock = form.stock + PurchaseLine(item.id, item.name, item.content.unit)
        )
    }

    /** Opened from the shopping list: the ticked lines, with the quantities asked for. Once only. */
    private fun withBasket(form: ExpenseForm, data: VillaData): ExpenseForm {
        saved[PRESET_DONE] = true
        val (products, free) = data.stock.boughtLines()
        val lines = form.stock + products.filter { line -> form.stock.none { it.itemId == line.itemId } }
        val names = products.map { it.itemName } + free.map { it.label }
        return form.copy(
            title = form.title.ifBlank { names.singleOrNull().orEmpty() },
            stock = lines,
            settles = (form.settles + free).distinctBy { it.shoppingItemId }
        )
    }

    /** Shows the latest version known, unless the same version is already being edited. */
    private suspend fun loadOriginal(id: String) {
        val expense = sync.villa().expense(id) ?: throw AppException(AppError.NOT_FOUND)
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

    /**
     * A product picked from the title menu names the expense and files it like its first purchase; a new one also receives it in stock,
     * with its quantity left to fill (the line can be removed).
     */
    fun useProduct(itemId: String) {
        val choices = state.value.choices ?: return
        val item = choices.stock.item(itemId)?.takeIf { !it.isArchived } ?: return
        // Benja's rule: a product already bought keeps the category chosen the first time; a new one
        // keeps whatever the user chose.
        val category =
            choices.firstCategories[item.name.trim().searchable()]
                ?.takeIf { id -> choices.categories.any { it.id == id } }
        val receives = state.value.isNew
        edit {
            copy(
                title = item.name,
                categoryId = category ?: categoryId,
                stock =
                if (!receives) {
                    stock
                } else {
                    // A product picked before for the title, still without quantity, gives way to this one.
                    val kept = stock.filterNot {
                        it.itemName == title &&
                            it.quantity.isBlank() &&
                            it.itemId != itemId
                    }
                    if (kept.any { it.itemId == itemId }) {
                        kept
                    } else {
                        kept +
                            PurchaseLine(item.id, item.name, item.content.unit)
                    }
                }
            )
        }
    }

    fun submit() {
        val villaId = session.villa?.id ?: return
        val (form, _, _, _, original) = state.value
        if (drafts.state.value.importing || (expenseId != null && original == null)) return
        val content =
            form.content() ?: return mutableState.update { it.copy(fieldErrors = form.errors()) }
        send {
            try {
                if (original == null) {
                    val sent = sync.create(NewOperation.OfExpense(form))
                    refused.saved(form.receipts)
                    mutableState.update { it.copy(sent = sent) }
                } else {
                    val result = expenses.update(original, content)
                    queue.add(villaId, OperationRef(OperationType.EXPENSE, result.id), form.receipts)
                    sync.refresh()
                }
            } catch (e: AppException) {
                if (e.error == AppError.INSUFFICIENT_CASH || e.error == AppError.VERSION_CONFLICT) {
                    sync.refresh()
                    villa.now()?.let(::offer)
                    if (original != null) loadOriginal(original.id)
                }
                throw e
            }
        }
    }

    /** Leaving without saving. */
    fun discard() {
        drafts.discard(state.value.form.receipts)
    }

    private fun keep() {
        saved[FORM] = Json.encodeToString(state.value.form)
    }

    companion object {
        /** Name of the route argument. */
        const val EXPENSE_ID = "expenseId"

        /** A purchase opened from this product. */
        const val STOCK_ITEM_ID = "stockItemId"

        /** A purchase of the lines ticked on the shopping list. */
        const val FROM_SHOPPING = "fromShopping"
        private const val PRESET_DONE = "presetDone"
        private const val FORM = "form"
        private const val VERSION = "version"
    }
}
