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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.StockCategory
import tn.villaflow.app.domain.StockField
import tn.villaflow.app.domain.StockItem
import tn.villaflow.app.domain.StockItemForm
import tn.villaflow.app.domain.StockRepository
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.catalogProduct
import tn.villaflow.app.ui.SubmitViewModel

data class StockItemFormState(
    val form: StockItemForm,
    val isNew: Boolean,
    val categories: List<StockCategory> = emptyList(),
    /** The product as saved, for an edit. */
    val original: StockItem? = null,
    /** Once it has movements, its unit no longer changes. */
    val unitLocked: Boolean = false,
    /** Errors show once the person tried to save. */
    val touched: Boolean = false,
    val loaded: Boolean = false,
    /** Picked from the list: name, category and unit are already filled in. */
    val fromCatalog: Boolean = false
) {
    val fieldErrors: Map<StockField, AppError> get() = if (touched) form.errors(isNew) else emptyMap()
}

/** Creates a product, or edits the one whose id is in the route. Online only, like every change. */
@HiltViewModel
class StockItemFormViewModel @Inject constructor(
    private val stock: StockRepository,
    private val villa: CurrentVilla,
    private val sync: Synchronizer,
    private val session: SessionStore,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    private val itemId: String? = saved[ITEM_ID]
    private val preset = saved.get<String>(PRESET)?.let(::catalogProduct)
    private val restored = saved.get<String>(FORM)?.let { Json.decodeFromString<StockItemForm>(it) }
    private val mutableState =
        MutableStateFlow(
            StockItemFormState(
                form = restored ?: StockItemForm(operationId = UUID.randomUUID().toString()),
                isNew = itemId == null,
                fromCatalog = preset != null
            )
        )
    val state: StateFlow<StockItemFormState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val data = villa.data.filterNotNull().first()
            val categories = data.stock.categories.filter { it.isActive }
            val original = itemId?.let { data.stock.item(it) }
            mutableState.update { current ->
                val form =
                    restored ?: when {
                        original != null -> StockItemForm.of(original, current.form.operationId)
                        preset != null ->
                            current.form.copy(
                                name = preset.name,
                                categoryId =
                                categories.firstOrNull { it.name == preset.categoryName }?.id
                                    ?: categories.firstOrNull()?.id,
                                unit = preset.unit,
                                // Both are asked for, not assumed.
                                quantity = "",
                                minimum = ""
                            )
                        else -> current.form.copy(categoryId = categories.firstOrNull()?.id)
                    }
                current.copy(
                    form = form,
                    categories = categories,
                    original = original,
                    unitLocked = original != null && data.stock.movementsOf(original.id).isNotEmpty(),
                    loaded = true
                )
            }
        }
    }

    fun edit(change: StockItemForm.() -> StockItemForm) {
        mutableState.update { it.copy(form = it.form.change()) }
        saved[FORM] = Json.encodeToString(StockItemForm.serializer(), state.value.form)
        if (submit.value.error != null) reset()
    }

    fun save() {
        val current = state.value
        mutableState.update { it.copy(touched = true) }
        if (current.form.errors(current.isNew).isNotEmpty()) return
        val content = current.form.content() ?: return
        val villaId = session.villa?.id ?: return reject(AppError.NOT_AUTHENTICATED)
        send {
            try {
                val original = current.original
                if (original == null) {
                    stock.create(
                        villaId,
                        content,
                        current.form.startingQuantity()!!,
                        current.form.operationId
                    )
                } else {
                    stock.update(original, content)
                }
            } finally {
                sync.refresh()
            }
        }
    }

    companion object {
        const val ITEM_ID = "itemId"
        const val PRESET = "preset"
        private const val FORM = "form"
    }
}
