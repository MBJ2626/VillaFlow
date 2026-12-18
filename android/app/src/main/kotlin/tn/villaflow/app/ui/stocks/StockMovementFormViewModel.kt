package tn.villaflow.app.ui.stocks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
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
import tn.villaflow.app.domain.StockMovementField
import tn.villaflow.app.domain.StockMovementForm
import tn.villaflow.app.domain.StockMovementKind
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.ui.SubmitViewModel
import tn.villaflow.app.ui.operations.RefusedEdit
import tn.villaflow.app.ui.villaToday

data class StockMovementFormState(
    /** Null until the product, or the refused movement, is read. */
    val form: StockMovementForm? = null,
    /** What the phone knows is there now. */
    val current: BigDecimal = BigDecimal.ZERO,
    val touched: Boolean = false,
    val loadError: AppError? = null,
    /** Once saved: false when it waits for the network. */
    val sent: Boolean = true
) {
    val fieldErrors: Map<StockMovementField, AppError>
        get() = if (touched) form?.errors(current, villaToday()).orEmpty() else emptyMap()
}

/** Records an entry, an exit or an adjustment; works offline. Also corrects one the server refused. */
@HiltViewModel
class StockMovementFormViewModel @Inject constructor(
    private val villa: CurrentVilla,
    private val sync: Synchronizer,
    files: ReceiptFiles,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    private val itemId: String? = saved[ITEM_ID]
    private val kind = saved.get<String>(KIND)?.let(StockMovementKind::valueOf)
    private val refused = RefusedEdit(saved[RefusedEdit.QUEUED_ID], sync, files)
    private val restored = saved.get<String>(FORM)?.let { Json.decodeFromString<StockMovementForm>(it) }
    private val mutableState = MutableStateFlow(StockMovementFormState(form = restored))
    val state: StateFlow<StockMovementFormState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val form = restored ?: start()
                mutableState.update { it.copy(form = form) }
                villa.data.filterNotNull().collect { data ->
                    mutableState.update { it.copy(current = data.stock.quantity(form.itemId)) }
                }
            } catch (e: AppException) {
                mutableState.update { it.copy(loadError = e.error) }
            }
        }
    }

    private suspend fun start(): StockMovementForm {
        (refused.read() as NewOperation.OfStockMovement?)?.let { return it.form }
        val item = sync.villa().stock.item(itemId ?: throw AppException(AppError.NOT_FOUND))
            ?: throw AppException(AppError.NOT_FOUND)
        if (item.isArchived) throw AppException(AppError.ALREADY_ARCHIVED)
        return StockMovementForm(
            operationId = UUID.randomUUID().toString(),
            itemId = item.id,
            itemName = item.name,
            unit = item.content.unit,
            kind = kind ?: StockMovementKind.IN,
            date = villaToday().toString()
        )
    }

    fun edit(change: StockMovementForm.() -> StockMovementForm) {
        val form = state.value.form ?: return
        mutableState.update { it.copy(form = form.change()) }
        saved[FORM] = Json.encodeToString(StockMovementForm.serializer(), form.change())
        if (submit.value.error != null) reset()
    }

    fun save() {
        val current = state.value
        val form = current.form ?: return
        mutableState.update { it.copy(touched = true) }
        if (form.errors(current.current, villaToday()).isNotEmpty()) return
        send {
            val sent = sync.create(NewOperation.OfStockMovement(form))
            mutableState.update { it.copy(sent = sent) }
        }
    }

    companion object {
        const val ITEM_ID = "itemId"
        const val KIND = "kind"
        private const val FORM = "form"
    }
}
