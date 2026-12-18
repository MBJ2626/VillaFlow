package tn.villaflow.app.ui.stocks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockReceptionField
import tn.villaflow.app.domain.StockReceptionForm
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.ui.SubmitViewModel
import tn.villaflow.app.ui.operations.RefusedEdit
import tn.villaflow.app.ui.villaToday

data class StockReceptionState(
    /** Null until the expense, or the refused reception, is read. */
    val form: StockReceptionForm? = null,
    val stock: StockData = StockData(),
    val touched: Boolean = false,
    val loadError: AppError? = null,
    /** Once saved: false when it waits for the network. */
    val sent: Boolean = true
) {
    val fieldErrors: Map<StockReceptionField, AppError>
        get() = if (touched) form?.errors(villaToday()).orEmpty() else emptyMap()
}

/** Brings into the stock the products of an expense already entered. Works offline. */
@HiltViewModel
class StockReceptionViewModel @Inject constructor(
    villa: CurrentVilla,
    private val sync: Synchronizer,
    files: ReceiptFiles,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    private val expenseId: String? = saved[EXPENSE_ID]
    private val refused = RefusedEdit(saved[RefusedEdit.QUEUED_ID], sync, files)
    private val restored = saved.get<String>(FORM)?.let { Json.decodeFromString<StockReceptionForm>(it) }
    private val mutableState = MutableStateFlow(StockReceptionState(form = restored))
    val state: StateFlow<StockReceptionState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val form = restored ?: start()
                mutableState.update { it.copy(form = form) }
            } catch (e: AppException) {
                mutableState.update { it.copy(loadError = e.error) }
            }
            villa.data.filterNotNull().collect { data -> mutableState.update { it.copy(stock = data.stock) } }
        }
    }

    private suspend fun start(): StockReceptionForm {
        (refused.read() as NewOperation.OfStockReception?)?.let { return it.form }
        val expense = sync.villa().expense(expenseId ?: throw AppException(AppError.NOT_FOUND))
            ?: throw AppException(AppError.NOT_FOUND)
        if (expense.voiding != null) throw AppException(AppError.ALREADY_VOIDED)
        return StockReceptionForm(
            operationId = UUID.randomUUID().toString(),
            expenseId = expense.id,
            expenseTitle = expense.content.title,
            date = minOf(expense.content.date, villaToday()).toString()
        )
    }

    fun edit(change: StockReceptionForm.() -> StockReceptionForm) {
        val form = state.value.form?.change() ?: return
        mutableState.update { it.copy(form = form) }
        saved[FORM] = Json.encodeToString(StockReceptionForm.serializer(), form)
        if (submit.value.error != null) reset()
    }

    fun save() {
        val form = state.value.form ?: return
        mutableState.update { it.copy(touched = true) }
        if (form.errors(villaToday()).isNotEmpty()) return
        send {
            val sent = sync.create(NewOperation.OfStockReception(form))
            mutableState.update { it.copy(sent = sent) }
        }
    }

    companion object {
        const val EXPENSE_ID = "expenseId"
        private const val FORM = "form"
    }
}
