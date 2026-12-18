package tn.villaflow.app.ui.stocks

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.RestockSuggestion
import tn.villaflow.app.domain.ShoppingForm
import tn.villaflow.app.domain.ShoppingItem
import tn.villaflow.app.domain.ShoppingPriority
import tn.villaflow.app.domain.ShoppingState
import tn.villaflow.app.domain.StockData
import tn.villaflow.app.domain.StockRepository
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.openShopping
import tn.villaflow.app.domain.restockSuggestions
import tn.villaflow.app.ui.SubmitViewModel

data class ShoppingListState(
    val stock: StockData = StockData(),
    val toBuy: List<ShoppingItem> = emptyList(),
    val bought: List<ShoppingItem> = emptyList(),
    val suggestions: List<RestockSuggestion> = emptyList(),
    val loaded: Boolean = false
) {
    /** "Record the purchase" needs at least one ticked line. */
    val canRecord: Boolean get() = bought.isNotEmpty()
}

@HiltViewModel
class ShoppingListViewModel @Inject constructor(
    private val stock: StockRepository,
    villa: CurrentVilla,
    private val sync: Synchronizer
) : SubmitViewModel() {
    private val mutableState = MutableStateFlow(ShoppingListState())
    val state: StateFlow<ShoppingListState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            villa.data.filterNotNull().collect { data ->
                val open = data.stock.openShopping()
                mutableState.value =
                    ShoppingListState(
                        stock = data.stock,
                        toBuy = open.filter { it.state == ShoppingState.TO_BUY },
                        bought = open.filter { it.state == ShoppingState.BOUGHT },
                        suggestions = data.stock.restockSuggestions(),
                        loaded = true
                    )
            }
        }
    }

    /** Works offline: the line waits in the outbox like an expense. */
    fun add(form: ShoppingForm) {
        if (form.errors().isNotEmpty()) return reject(form.errors().values.first())
        send { sync.create(NewOperation.OfShoppingItem(form)) }
    }

    fun addSuggestion(suggestion: RestockSuggestion) =
        add(ShoppingForm.of(suggestion.item.item, newId(), suggestion.quantity))

    fun addAll() {
        val all = state.value.suggestions
        if (all.isEmpty()) return
        send {
            all.forEach {
                sync.create(NewOperation.OfShoppingItem(ShoppingForm.of(it.item.item, newId(), it.quantity)))
            }
        }
    }

    /** Ticked in the shop, unticked by mistake. Online only, like every change. */
    fun toggle(line: ShoppingItem) = change(line) {
        stock.setShoppingState(
            line,
            if (line.state == ShoppingState.BOUGHT) ShoppingState.TO_BUY else ShoppingState.BOUGHT
        )
    }

    fun edit(line: ShoppingItem, wanted: String, priority: ShoppingPriority) =
        change(line) { stock.updateShopping(line, wanted, priority) }

    /** Off the list, still in the history. */
    fun remove(line: ShoppingItem) = change(line) { stock.setShoppingState(line, ShoppingState.CANCELLED) }

    fun forgetError() = reset()

    private fun change(line: ShoppingItem, block: suspend () -> Unit) {
        // The server does not know a line still waiting to be sent.
        if (line.local != null) return reject(AppError.NETWORK)
        send {
            try {
                block()
            } finally {
                sync.refresh()
            }
        }
    }

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
    }
}
