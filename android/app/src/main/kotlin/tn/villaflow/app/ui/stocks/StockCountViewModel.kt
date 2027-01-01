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
import tn.villaflow.app.domain.CountEntry
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.ReceiptFiles
import tn.villaflow.app.domain.StockCategory
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.TrackedItem
import tn.villaflow.app.domain.changes
import tn.villaflow.app.domain.toForm
import tn.villaflow.app.ui.SubmitViewModel
import tn.villaflow.app.ui.operations.RefusedEdit
import tn.villaflow.app.ui.villaToday

data class StockCountState(
    /** Null until the villa was read once. */
    val items: List<TrackedItem>? = null,
    val categories: List<StockCategory> = emptyList(),
    /** What was typed, by product. */
    val typed: Map<String, String> = emptyMap(),
    val categoryId: String? = null,
    /** The recap before sending. */
    val reviewing: Boolean = false,
    /** Once saved: false when it waits for the network. */
    val sent: Boolean = true
) {
    val entries: List<CountEntry> = items.orEmpty().map { CountEntry(it, typed[it.item.id].orEmpty()) }
    val shown: List<CountEntry> = entries.filter {
        categoryId == null ||
            it.tracked.item.content.categoryId == categoryId
    }
    val changes: List<CountEntry> = entries.changes()
    val hasInvalid: Boolean = entries.any { it.isInvalid }
    val usedCategories: List<StockCategory> =
        items.orEmpty().map { it.item.content.categoryId }.toSet().let { used ->
            categories.filter {
                it.id in
                    used
            }
        }
}

/**
 * The quick inventory: counts typed one after the other, a recap, then one operation for the whole
 * count, sent at once or when the network comes back. Also reopens a count the server refused.
 */
@HiltViewModel
class StockCountViewModel @Inject constructor(
    villa: CurrentVilla,
    private val sync: Synchronizer,
    files: ReceiptFiles,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    private val refused = RefusedEdit(saved[RefusedEdit.QUEUED_ID], sync, files)
    private val operationId: String =
        saved[OPERATION_ID] ?: UUID.randomUUID().toString().also { saved[OPERATION_ID] = it }
    private val mutableState = MutableStateFlow(
        StockCountState(
            typed = saved.get<String>(TYPED)?.let {
                Json.decodeFromString<Map<String, String>>(it)
            }.orEmpty()
        )
    )
    val state: StateFlow<StockCountState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            (refused.read() as NewOperation.OfStockCount?)?.let { old ->
                saved[OPERATION_ID] = old.form.operationId
                mutableState.update { state ->
                    state.copy(
                        typed = old.form.lines.associate {
                            it.itemId to
                                it.counted
                        }
                    )
                }
            }
            villa.data.filterNotNull().collect { data ->
                mutableState.update {
                    it.copy(items = data.stock.tracked(), categories = data.stock.categories)
                }
            }
        }
    }

    fun type(itemId: String, text: String) {
        mutableState.update { it.copy(typed = it.typed + (itemId to text)) }
        saved[TYPED] = Json.encodeToString(state.value.typed)
        if (submit.value.error != null) reset()
    }

    fun category(id: String?) = mutableState.update { it.copy(categoryId = id) }

    fun review() = mutableState.update { it.copy(reviewing = !it.hasInvalid && it.changes.isNotEmpty()) }

    fun correct() = mutableState.update { it.copy(reviewing = false) }

    fun save() {
        val current = state.value
        if (current.changes.isEmpty() || current.hasInvalid) return
        val id = saved[OPERATION_ID] ?: operationId
        send {
            val sent = sync.create(
                NewOperation.OfStockCount(current.entries.toForm(id, villaToday().toString()))
            )
            mutableState.update { it.copy(sent = sent) }
        }
    }

    companion object {
        private const val OPERATION_ID = "operationId"
        private const val TYPED = "typed"
    }
}
